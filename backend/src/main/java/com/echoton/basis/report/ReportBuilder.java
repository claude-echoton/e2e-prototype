package com.echoton.basis.report;

import com.echoton.basis.lauf.Lauf;
import com.echoton.basis.lauf.LaufEreignis;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Baut das Report-ZIP eines Laufs. Texte und das Trace-Archiv werden maskiert, {@code storageState}-Dateien
 * kommen nie hinein.
 */
public final class ReportBuilder {

    private static final Set<String> BINAER = Set.of("png", "jpg", "jpeg", "gif", "webp", "webm", "mp4", "ico",
            "woff", "woff2", "ttf", "otf", "zip");

    private final ObjectMapper json = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

    /**
     * @param szenarioTitel {@code null}, wenn das Szenario nicht mehr im Paket steht
     * @param laufPfad      Verzeichnis des Laufs ({@code runs/<id>}), Artefakte liegen darunter in {@code ergebnis/}
     */
    public record Eingabe(Lauf lauf, String szenarioTitel, String szenarioVersion, List<LaufEreignis> ereignisse,
            Path laufPfad, Map<String, Object> umgebung, List<String> secrets) {
    }

    public void bauen(Eingabe e, OutputStream ziel) throws IOException {
        Maskierung maske = new Maskierung(e.secrets());
        try (ZipOutputStream zip = new ZipOutputStream(ziel, StandardCharsets.UTF_8)) {
            Set<String> namen = new HashSet<>();
            text(zip, namen, "bericht.json", maske.maskiere(json.writeValueAsString(eckdaten(e))));
            text(zip, namen, "schritte.txt", maske.maskiere(schritte(e.ereignisse())));
            text(zip, namen, "logs.txt", maske.maskiere(logs(e.ereignisse())));
            text(zip, namen, "umgebung.json", maske.maskiere(json.writeValueAsString(e.umgebung())));
            artefakte(zip, namen, e.laufPfad().resolve("ergebnis"), maske);
        }
    }

    private ObjectNode eckdaten(Eingabe e) {
        Lauf l = e.lauf();
        ObjectNode n = json.createObjectNode();
        n.put("laufId", l.id());
        n.put("szenarioId", l.szenarioId());
        n.put("szenarioTitel", e.szenarioTitel());
        n.put("szenarioVersion", e.szenarioVersion());
        n.put("paketVersion", l.paketVersion());
        n.put("gestartetVon", l.name());
        n.put("status", l.status().wert());
        n.put("fehlerklasse", l.fehlerklasse() == null ? null : l.fehlerklasse().wert());
        n.put("fehlermeldung", l.fehlermeldung());
        n.put("angelegtAm", String.valueOf(l.angelegtAm()));
        n.put("gestartetAm", l.gestartetAm() == null ? null : l.gestartetAm().toString());
        n.put("beendetAm", l.beendetAm() == null ? null : l.beendetAm().toString());
        return n;
    }

    private String schritte(List<LaufEreignis> ereignisse) {
        StringBuilder sb = new StringBuilder();
        for (LaufEreignis ev : ereignisse) {
            if (!ev.typ().equals("schritt")) {
                continue;
            }
            JsonNode k = lesen(ev.daten());
            sb.append(ev.zeit()).append(' ').append(k.path("status").asText()).append(' ')
                    .append(k.path("name").asText());
            if (k.has("dauerMs")) {
                sb.append(" (").append(k.get("dauerMs").asLong()).append(" ms)");
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    private String logs(List<LaufEreignis> ereignisse) {
        StringBuilder sb = new StringBuilder();
        for (LaufEreignis ev : ereignisse) {
            if (!ev.typ().equals("log")) {
                continue;
            }
            JsonNode k = lesen(ev.daten());
            sb.append(ev.zeit()).append(" [").append(k.path("quelle").asText("stdout")).append("] ")
                    .append(k.path("text").asText()).append('\n');
        }
        return sb.toString();
    }

    private JsonNode lesen(String daten) {
        try {
            return json.readTree(daten);
        } catch (IOException ex) {
            throw new IllegalStateException("Ereignis nicht lesbar: " + ex.getMessage(), ex);
        }
    }

    private void artefakte(ZipOutputStream zip, Set<String> namen, Path ergebnis, Maskierung maske)
            throws IOException {
        if (!Files.isDirectory(ergebnis)) {
            return;
        }
        List<Path> dateien;
        try (Stream<Path> s = Files.walk(ergebnis)) {
            dateien = s.filter(p -> Files.isRegularFile(p, java.nio.file.LinkOption.NOFOLLOW_LINKS)).sorted().toList();
        }
        for (Path datei : dateien) {
            String relativ = ergebnis.relativize(datei).toString().replace('\\', '/');
            String name = datei.getFileName().toString();
            String klein = name.toLowerCase(Locale.ROOT);
            if (klein.contains("storagestate") || klein.contains("storage-state")) {
                continue;
            }
            String flach = relativ.replace('/', '_');
            if (klein.endsWith(".png") || klein.endsWith(".jpg") || klein.endsWith(".jpeg")) {
                bytes(zip, namen, "screenshots/" + flach, Files.readAllBytes(datei));
            } else if (klein.endsWith(".zip") && klein.contains("trace")) {
                bytes(zip, namen, "trace/" + flach, traceMaskieren(Files.readAllBytes(datei), maske));
            }
        }
    }

    private byte[] traceMaskieren(byte[] archiv, Maskierung maske) throws IOException {
        ByteArrayOutputStream aus = new ByteArrayOutputStream();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(archiv), StandardCharsets.UTF_8);
                ZipOutputStream out = new ZipOutputStream(aus, StandardCharsets.UTF_8)) {
            Set<String> vergeben = new HashSet<>();
            ZipEntry eintrag;
            while ((eintrag = in.getNextEntry()) != null) {
                if (eintrag.isDirectory()) {
                    continue;
                }
                byte[] inhalt = in.readAllBytes();
                String name = maske.maskiere(eintrag.getName()).replaceAll("^[/\\\\]+", "").replace("../", "");
                for (int i = 2; !vergeben.add(name); i++) {
                    name = i + "-" + name;
                }
                out.putNextEntry(new ZipEntry(name));
                out.write(binaer(eintrag.getName()) ? inhalt : maske.maskiere(inhalt));
                out.closeEntry();
            }
        }
        return aus.toByteArray();
    }

    private static boolean binaer(String name) {
        int punkt = name.lastIndexOf('.');
        return punkt >= 0 && BINAER.contains(name.substring(punkt + 1).toLowerCase(Locale.ROOT));
    }

    private void text(ZipOutputStream zip, Set<String> namen, String name, String inhalt) throws IOException {
        bytes(zip, namen, name, inhalt.getBytes(StandardCharsets.UTF_8));
    }

    private void bytes(ZipOutputStream zip, Set<String> namen, String name, byte[] inhalt) throws IOException {
        String eindeutig = name;
        for (int i = 2; !namen.add(eindeutig); i++) {
            eindeutig = i + "-" + name;
        }
        zip.putNextEntry(new ZipEntry(eindeutig));
        zip.write(inhalt);
        zip.closeEntry();
    }

    /** Alle Secrets samt dem Basic-Auth-Wert {@code benutzer:passwort}. */
    public static List<String> secretsMitBasicAuth(String benutzer, String passwort, List<String> weitere) {
        List<String> alle = new ArrayList<>(weitere);
        alle.add(passwort);
        alle.add(benutzer + ":" + passwort);
        return alle;
    }
}
