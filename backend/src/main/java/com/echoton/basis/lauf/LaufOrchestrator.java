package com.echoton.basis.lauf;

import com.echoton.basis.konfiguration.Konfiguration;
import com.echoton.basis.paket.PaketHolder;
import com.echoton.basis.paket.Szenario;
import com.echoton.basis.paket.Voraussetzungspruefung;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.runtime.ShutdownEvent;
import io.quarkus.runtime.StartupEvent;
import io.quarkus.runtime.LaunchMode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.eclipse.microprofile.config.ConfigProvider;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

/**
 * Führt Läufe nacheinander aus: pro Instanz läuft immer nur ein Lauf, weitere Starts warten in der Reihenfolge ihres
 * Eingangs. Jeder Lauf ist ein Kindprozess mit Playwright Test, dessen Ereignisse (ADR 0001) hier ausgewertet werden.
 */
@ApplicationScoped
public class LaufOrchestrator {

    private static final Logger LOG = Logger.getLogger(LaufOrchestrator.class);
    private static final int MAX_LOG_EREIGNISSE = 1000;
    private static final int MAX_ERGEBNISSE = 200;
    private static final Set<String> UMGEBUNG_UEBERNEHMEN = Set.of("PATH", "HOME", "USER", "LANG", "LC_ALL", "TMPDIR",
            "TZ", "DISPLAY", "HTTP_PROXY", "HTTPS_PROXY", "NO_PROXY", "http_proxy", "https_proxy", "no_proxy");

    @Inject
    LaufRepository repository;
    @Inject
    PaketHolder paketHolder;
    @Inject
    Konfiguration konfiguration;
    @Inject
    ObjectMapper json;
    @Inject
    Voraussetzungspruefung pruefung;
    @Inject
    ProtokollRepository protokoll;

    @ConfigProperty(name = "basis.runner.befehl")
    String runnerBefehl;
    @ConfigProperty(name = "basis.daten.pfad")
    String datenPfad;
    @ConfigProperty(name = "basis.paket.verzeichnis")
    String paketVerzeichnis;
    @ConfigProperty(name = "basis.lauf.zeitlimit-sekunden")
    Optional<Integer> zeitlimitSekunden;
    @ConfigProperty(name = "basis.undo.konfiguration", defaultValue = "/opt/basis/runtime/dist/undo.config.js")
    String undoKonfiguration;
    @ConfigProperty(name = "basis.lauf.nachfrist-sekunden", defaultValue = "15")
    int nachfristSekunden;

    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "lauf-worker");
        t.setDaemon(true);
        return t;
    });
    private final Map<String, String> tokens = new ConcurrentHashMap<>();
    private final SecureRandom zufall = new SecureRandom();
    private final Object sperre = new Object();
    /** Wartende und laufender Lauf in Eingangsreihenfolge, geschützt durch {@link #sperre}. */
    private final Map<String, Eintrag> offene = new java.util.LinkedHashMap<>();
    private volatile Process laufenderProzess;

    private static final class Eintrag {
        final Lauf lauf;
        /** Fehlt bei einem Undo-Lauf: Er braucht das Szenario nicht, nur das Protokoll. */
        final Szenario szenario;
        boolean gestartet;
        volatile boolean abgebrochen;
        Process prozess;

        Eintrag(Lauf lauf, Szenario szenario) {
            this.lauf = lauf;
            this.szenario = szenario;
        }
    }

    /** Aktueller Lauf (falls einer läuft) und die wartenden Läufe in Reihenfolge ihres Starts. */
    public record Warteschlange(Lauf aktuell, List<Lauf> wartend) {
    }

    public enum Abbruch { ABGEBROCHEN, UNBEKANNT }

    void beimStart(@Observes StartupEvent event) {
        for (String id : repository.unterbrocheneAbschliessen("Backend wurde während des Laufs beendet", Instant.now())) {
            statusEreignis(id, LaufStatus.FEHLGESCHLAGEN, Fehlerklasse.TOOL, "Backend wurde während des Laufs beendet");
            LOG.warnf("Unterbrochener Lauf %s als fehlgeschlagen markiert", id);
        }
    }

    void beimEnde(@Observes ShutdownEvent event) {
        worker.shutdownNow();
        Process p = laufenderProzess;
        if (p != null) {
            beenden(p);
        }
    }

    public Lauf starten(Szenario szenario, String name, boolean datenModus) {
        Lauf lauf = new Lauf(UUID.randomUUID().toString(), szenario.id(), szenarioVersion(szenario),
                paketHolder.paket().version(), name == null || name.isBlank() ? null : name.strip(), datenModus,
                LaufStatus.WARTEND, null, null, Instant.now(),
                null, null);
        Eintrag eintrag = new Eintrag(lauf, szenario);
        synchronized (sperre) {
            repository.anlegen(lauf);
            statusEreignis(lauf.id(), LaufStatus.WARTEND, null, null);
            offene.put(lauf.id(), eintrag);
        }
        worker.execute(() -> ausfuehren(eintrag));
        return lauf;
    }

    /** Version eines Szenarios: die ersten 12 Hex-Zeichen des SHA-256 seines Texts (das Manifest führt keine eigene). */
    static String szenarioVersion(Szenario szenario) {
        try {
            byte[] hash = java.security.MessageDigest.getInstance("SHA-256")
                    .digest((szenario.text() == null ? "" : szenario.text()).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(hash, 0, 6);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public boolean undoLaeuft(String originalId) {
        synchronized (sperre) {
            return offene.values().stream().anyMatch(e -> originalId.equals(e.lauf.undoVon()));
        }
    }

    /**
     * Startet den Undo-Lauf für das Protokoll eines beendeten Laufs. Die offenen Einträge liest der Lauf erst beim
     * Start, nicht beim Einreihen. Ist für diesen Lauf schon ein Undo eingereiht oder aktiv, ist das Ergebnis leer.
     */
    public Optional<Lauf> undoStarten(Lauf original) {
        Lauf lauf = new Lauf(UUID.randomUUID().toString(), original.szenarioId(), null,
                paketHolder.paket().version(), null, false, LaufStatus.WARTEND, null, null, Instant.now(), null, null,
                LaufModus.UNDO, original.id());
        Eintrag eintrag = new Eintrag(lauf, null);
        synchronized (sperre) {
            if (offene.values().stream().anyMatch(e -> original.id().equals(e.lauf.undoVon()))) {
                return Optional.empty();
            }
            repository.anlegen(lauf);
            statusEreignis(lauf.id(), LaufStatus.WARTEND, null, null);
            offene.put(lauf.id(), eintrag);
        }
        worker.execute(() -> ausfuehren(eintrag));
        return Optional.of(lauf);
    }

    public Warteschlange warteschlange() {
        List<Eintrag> eintraege;
        synchronized (sperre) {
            eintraege = new ArrayList<>(offene.values());
        }
        Lauf aktuell = null;
        List<Lauf> wartend = new ArrayList<>();
        for (Eintrag e : eintraege) {
            Lauf lauf = repository.laden(e.lauf.id()).orElse(e.lauf);
            if (lauf.status() == LaufStatus.LAEUFT) {
                aktuell = lauf;
            } else if (lauf.status() == LaufStatus.WARTEND) {
                wartend.add(lauf);
            }
        }
        return new Warteschlange(aktuell, List.copyOf(wartend));
    }

    /**
     * Bricht einen wartenden oder laufenden Lauf ab. Der Lauf endet als fehlgeschlagen, ein Undo löst das nicht aus.
     * Bei einem laufenden Lauf wird der Kindprozessbaum beendet, das bisherige Protokoll bleibt erhalten.
     */
    public Abbruch abbrechen(String laufId) {
        synchronized (sperre) {
            Eintrag e = offene.get(laufId);
            if (e == null) {
                return Abbruch.UNBEKANNT;
            }
            e.abgebrochen = true;
            if (!e.gestartet) {
                offene.remove(laufId);
                abschliessen(laufId, ABBRUCH);
            } else if (e.prozess != null) {
                beenden(e.prozess);
            }
            return Abbruch.ABGEBROCHEN;
        }
    }

    /** Nimmt ein Ereignis der Runtime über den Loopback-Endpunkt an. Das Token prüft der Aufrufer mit {@link #tokenGueltig}. */
    public void ereignisAnnehmen(String laufId, Ereignis ereignis) {
        if (ereignis.typ().equals("ende")) {
            throw new EreignisFehler("Das Ende eines Laufs meldet nur der Reporter über stdout");
        }
        speichern(laufId, ereignis);
    }

    public boolean tokenGueltig(String laufId, String token) {
        String erwartet = tokens.get(laufId);
        return erwartet != null && token != null && MessageDigest.isEqual(erwartet.getBytes(StandardCharsets.UTF_8),
                token.getBytes(StandardCharsets.UTF_8));
    }

    private void ausfuehren(Eintrag eintrag) {
        Lauf lauf = eintrag.lauf;
        Szenario szenario = eintrag.szenario;
        String id = lauf.id();
        synchronized (sperre) {
            if (eintrag.abgebrochen) {
                return;
            }
            eintrag.gestartet = true;
        }
        String token = neuesToken();
        tokens.put(id, token);
        Process prozess = null;
        try {
            repository.alsLaufendMarkieren(id, Instant.now());
            statusEreignis(id, LaufStatus.LAEUFT, null, null);
            List<String> fehlend = szenario == null ? List.of() : pruefung.fehlend(szenario);
            if (!fehlend.isEmpty()) {
                abschliessen(id, new EreignisAuswertung.Ergebnis(LaufStatus.FEHLGESCHLAGEN, Fehlerklasse.UMGEBUNG,
                        "Voraussetzung nicht erfüllt: " + String.join("; ", fehlend)));
                return;
            }
            Duration limit = zeitlimit(zeitlimitSekunden, szenario == null ? null : szenario.zeitlimitMinuten(),
                    konfiguration.szenarioZeitlimitMinuten());
            Path laufPfad = Path.of(datenPfad, "runs", id);
            Files.createDirectories(laufPfad);
            sessionsVerzeichnisAnlegen();
            Path undoProtokoll = null;
            if (szenario == null) {
                List<UndoEintrag> offene = protokoll.offene(lauf.undoVon());
                if (offene.isEmpty()) {
                    abschliessen(id, new EreignisAuswertung.Ergebnis(LaufStatus.BESTANDEN, null, null));
                    return;
                }
                undoProtokoll = laufPfad.resolve("undo-protokoll.json");
                List<UndoEintrag> umgekehrt = new ArrayList<>(offene);
                java.util.Collections.reverse(umgekehrt);
                Files.writeString(undoProtokoll, json.writeValueAsString(umgekehrt));
            }

            ProcessBuilder pb = new ProcessBuilder(befehl(szenario, laufPfad, limit));
            pb.directory(Path.of(paketVerzeichnis).toAbsolutePath().toFile());
            umgebung(pb.environment(), id, token, laufPfad, lauf.datenModus());
            if (undoProtokoll != null) {
                pb.environment().put("BASIS_UNDO_PROTOKOLL", undoProtokoll.toAbsolutePath().toString());
            }
            prozess = pb.start();
            laufenderProzess = prozess;
            synchronized (sperre) {
                eintrag.prozess = prozess;
                if (eintrag.abgebrochen) {
                    beenden(prozess);
                }
            }
            Auslesen auslesen = new Auslesen(id, prozess);
            auslesen.starten();

            boolean fertig = prozess.waitFor(limit.toSeconds() + nachfristSekunden, TimeUnit.SECONDS);
            if (!fertig) {
                beenden(prozess);
            }
            auslesen.warten();
            Integer exit = fertig ? prozess.exitValue() : null;
            abschliessen(id, eintrag.abgebrochen && auslesen.ende == null ? ABBRUCH
                    : EreignisAuswertung.abschliessen(auslesen.ende, exit, !fertig, auslesen.protokollfehler));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            if (prozess != null) {
                beenden(prozess);
            }
            abschliessen(id, eintrag.abgebrochen ? ABBRUCH : new EreignisAuswertung.Ergebnis(LaufStatus.FEHLGESCHLAGEN,
                    Fehlerklasse.TOOL, "Lauf wurde unterbrochen"));
        } catch (IOException | RuntimeException e) {
            LOG.errorf(e, "Lauf %s nicht ausführbar", id);
            abschliessen(id, eintrag.abgebrochen ? ABBRUCH : new EreignisAuswertung.Ergebnis(LaufStatus.FEHLGESCHLAGEN,
                    Fehlerklasse.TOOL, "Testprozess nicht ausführbar: " + e.getMessage()));
        } finally {
            if (prozess != null) {
                beenden(prozess);
            }
            laufenderProzess = null;
            synchronized (sperre) {
                offene.remove(id);
            }
            tokens.remove(id);
            logZaehler.remove(id);
            ergebnisZaehler.remove(id);
        }
    }

    /** Reihenfolge: technische Überschreibung (Tests), Zeitlimit des Szenarios aus dem Manifest, Default der Instanz. */
    static Duration zeitlimit(Optional<Integer> ueberschreibungSekunden, Integer szenarioMinuten, int standardMinuten) {
        return ueberschreibungSekunden.map(Duration::ofSeconds)
                .orElseGet(() -> Duration.ofMinutes(szenarioMinuten != null ? szenarioMinuten : standardMinuten));
    }

    /** Die gespeicherten Sessions der Personas darf nur der Container-Benutzer lesen. */
    private void sessionsVerzeichnisAnlegen() throws IOException {
        Path sessions = Path.of(datenPfad, "sessions");
        Files.createDirectories(sessions);
        try {
            Files.setPosixFilePermissions(sessions, PosixFilePermissions.fromString("rwx------"));
        } catch (UnsupportedOperationException e) {
            LOG.warnf("Dateirechte für %s nicht setzbar", sessions);
        }
    }

    private List<String> befehl(Szenario szenario, Path laufPfad, Duration limit) {
        List<String> befehl = new ArrayList<>(List.of(runnerBefehl.strip().split("\\s+")));
        befehl.add("--workers=1");
        befehl.add("--timeout=" + limit.toMillis());
        befehl.add("--output=" + laufPfad.toAbsolutePath().resolve("ergebnis"));
        if (szenario == null) {
            // Der Undo-Lauf ist ein Spec der Runtime, nicht des Pakets: eigene Konfiguration statt Dateifilter
            befehl.removeIf(arg -> arg.startsWith("--config="));
            befehl.add("--config=" + undoKonfiguration);
            return befehl;
        }
        // Playwright filtert Positionsargumente als Regex auf den Dateipfad, daher exakt verankern
        befehl.add("/" + szenario.spec().replaceAll("[.*+?^${}()|\\[\\]\\\\]", "\\\\$0") + "$");
        return befehl;
    }

    private void umgebung(Map<String, String> env, String laufId, String token, Path laufPfad, boolean datenModus)
            throws IOException {
        Map<String, String> eigene = System.getenv();
        env.clear();
        eigene.forEach((k, v) -> {
            if (UMGEBUNG_UEBERNEHMEN.contains(k) || k.startsWith("PLAYWRIGHT_") || k.startsWith("NODE_")) {
                env.put(k, v);
            }
        });
        List<Map<String, String>> personas = konfiguration.personas().stream()
                .map(p -> Map.of("name", p.name(), "rolle", p.rolle(), "benutzername", p.benutzername(),
                        "passwort", p.passwort()))
                .toList();
        env.put("BASIS_LAUF_ID", laufId);
        env.put("BASIS_LAUF_TOKEN", token);
        env.put("BASIS_LOOPBACK_URL", "http://127.0.0.1:" + httpPort());
        env.put("BASIS_LAUF_PFAD", laufPfad.toAbsolutePath().toString());
        env.put("BASIS_PAKET_PFAD", Path.of(paketVerzeichnis).toAbsolutePath().toString());
        env.put("BASIS_SESSIONS_PFAD", Path.of(datenPfad, "sessions").toAbsolutePath().toString());
        env.put("BASIS_ARTEFAKTE", konfiguration.artefakteAufzeichnen() ? "an" : "aus");
        env.put("BASIS_APP_URL", konfiguration.appUrl().toString());
        env.put("BASIS_IDP_URL", konfiguration.idpUrl().toString());
        env.put("BASIS_PERSONAS", json.writeValueAsString(personas));
        if (datenModus) {
            env.put("BASIS_DATEN_MODUS", "1");
        }
    }

    static int httpPort() {
        String name = LaunchMode.current() == LaunchMode.TEST ? "quarkus.http.test-port" : "quarkus.http.port";
        return ConfigProvider.getConfig().getValue(name, Integer.class);
    }

    private String neuesToken() {
        byte[] bytes = new byte[32];
        zufall.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static final EreignisAuswertung.Ergebnis ABBRUCH = new EreignisAuswertung.Ergebnis(
            LaufStatus.FEHLGESCHLAGEN, null, "Vom Nutzer abgebrochen");

    private static void beenden(Process p) {
        p.descendants().forEach(ProcessHandle::destroyForcibly);
        p.destroyForcibly();
    }

    private void abschliessen(String id, EreignisAuswertung.Ergebnis ergebnis) {
        repository.abschliessen(id, ergebnis.status(), ergebnis.klasse(), ergebnis.meldung(), Instant.now());
        statusEreignis(id, ergebnis.status(), ergebnis.klasse(), ergebnis.meldung());
    }

    private void statusEreignis(String id, LaufStatus status, Fehlerklasse klasse, String meldung) {
        ObjectNode knoten = json.createObjectNode();
        knoten.put("basis", Ereignis.VERSION).put("typ", "status").put("status", status.wert());
        if (klasse != null) {
            knoten.put("fehlerklasse", klasse.wert());
        }
        if (meldung != null) {
            knoten.put("fehlermeldung", meldung);
        }
        repository.ereignisAnhaengen(id, Instant.now(), "status", knoten.toString());
    }

    private final Map<String, AtomicInteger> ergebnisZaehler = new ConcurrentHashMap<>();
    private final Map<String, AtomicInteger> logZaehler = new ConcurrentHashMap<>();

    private void speichern(String id, Ereignis ereignis) {
        if (ereignis.typ().equals("undo-ergebnis")) {
            undoErgebnisFesthalten(id, ereignis);
        }
        if (ereignis.typ().equals("log")
                && logZaehler.computeIfAbsent(id, k -> new AtomicInteger()).incrementAndGet() > MAX_LOG_EREIGNISSE) {
            return;
        }
        if (ereignis.typ().equals("ergebnis")
                && ergebnisZaehler.computeIfAbsent(id, k -> new AtomicInteger()).incrementAndGet() > MAX_ERGEBNISSE) {
            throw new EreignisFehler("Zu viele Ergebnisse (höchstens " + MAX_ERGEBNISSE + " je Lauf)");
        }
        repository.ereignisAnhaengen(id, Instant.now(), ereignis.typ(), ereignis.json().toString());
    }

    /** Ergebnis sofort im Protokoll des Ursprungslaufs, auch wenn der Undo-Lauf danach abbricht. */
    private void undoErgebnisFesthalten(String id, Ereignis ereignis) {
        Lauf lauf = repository.laden(id).orElseThrow(() -> new EreignisFehler("Lauf unbekannt"));
        if (lauf.modus() != LaufModus.UNDO) {
            throw new EreignisFehler("Ein Undo-Ergebnis meldet nur ein Undo-Lauf");
        }
        int nr = ereignis.json().path("nr").asInt();
        UndoStatus status = UndoStatus.von(ereignis.text("status"));
        if (!protokoll.ergebnisSetzen(lauf.undoVon(), nr, status, ereignis.text("meldung"), Instant.now())) {
            throw new EreignisFehler("Kein offener Undo-Eintrag mit Nr. " + nr);
        }
    }

    /** Liest stdout (Ereignisse) und stderr (Logzeilen) des Kindprozesses. */
    private final class Auslesen {
        private final String id;
        private final Process prozess;
        private final AtomicInteger logs = new AtomicInteger();
        private Thread out;
        private Thread err;
        volatile Ereignis ende;
        volatile String protokollfehler;

        Auslesen(String id, Process prozess) {
            this.id = id;
            this.prozess = prozess;
        }

        void starten() {
            out = new Thread(() -> lesen(prozess.getInputStream(), "stdout"), "lauf-stdout");
            err = new Thread(() -> lesen(prozess.getErrorStream(), "stderr"), "lauf-stderr");
            out.start();
            err.start();
        }

        void warten() throws InterruptedException {
            out.join(5000);
            err.join(5000);
        }

        private void lesen(java.io.InputStream strom, String quelle) {
            try (BufferedReader r = new BufferedReader(new InputStreamReader(strom, StandardCharsets.UTF_8))) {
                String zeile;
                while ((zeile = r.readLine()) != null) {
                    verarbeiten(zeile, quelle);
                }
            } catch (IOException e) {
                LOG.debugf("Ausgabe von Lauf %s beendet: %s", id, e.getMessage());
            }
        }

        private void verarbeiten(String zeile, String quelle) {
            try {
                Optional<Ereignis> ereignis = quelle.equals("stdout") ? EreignisAuswertung.lesen(zeile)
                        : Optional.empty();
                if (ereignis.isPresent()) {
                    if (ereignis.get().typ().equals("ende")) {
                        ende = ereignis.get();
                    }
                    speichern(id, ereignis.get());
                } else if (!zeile.isBlank() && logs.incrementAndGet() <= MAX_LOG_EREIGNISSE) {
                    ObjectNode log = json.createObjectNode();
                    log.put("basis", Ereignis.VERSION).put("typ", "log").put("quelle", quelle).put("text", zeile);
                    repository.ereignisAnhaengen(id, Instant.now(), "log", log.toString());
                }
            } catch (EreignisFehler e) {
                if (protokollfehler == null) {
                    protokollfehler = e.getMessage();
                }
            }
        }
    }
}
