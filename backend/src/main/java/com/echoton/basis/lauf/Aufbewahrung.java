package com.echoton.basis.lauf;

import com.echoton.basis.konfiguration.Konfiguration;
import io.quarkus.runtime.ShutdownEvent;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

/**
 * Räumt beendete Läufe samt Reportdateien nach {@code retentionTage} auf. Läufe mit Undo-Einträgen bleiben erhalten
 * (ADR 0002), bis das Protokoll leer ist.
 */
@ApplicationScoped
public class Aufbewahrung {

    private static final Logger LOG = Logger.getLogger(Aufbewahrung.class);

    @Inject
    LaufRepository repository;
    @Inject
    Konfiguration konfiguration;

    @ConfigProperty(name = "basis.daten.pfad")
    String datenPfad;

    private ScheduledExecutorService planer;

    void beimStart(@Observes StartupEvent event) {
        planer = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "aufbewahrung");
            t.setDaemon(true);
            return t;
        });
        planer.scheduleWithFixedDelay(this::sicherAusfuehren, 0, 6, TimeUnit.HOURS);
    }

    void beimEnde(@Observes ShutdownEvent event) {
        if (planer != null) {
            planer.shutdownNow();
        }
    }

    private void sicherAusfuehren() {
        try {
            int anzahl = bereinigen(Instant.now());
            if (anzahl > 0) {
                LOG.infof("Aufbewahrung: %d Läufe gelöscht", anzahl);
            }
        } catch (RuntimeException e) {
            LOG.error("Aufbewahrung fehlgeschlagen", e);
        }
    }

    /** Liefert die Anzahl gelöschter Läufe. Bleibt ein Verzeichnis zurück, ist es ohne Datenbankzeile harmlos. */
    public int bereinigen(Instant jetzt) {
        Instant grenze = jetzt.minus(Duration.ofDays(konfiguration.retentionTage()));
        int geloescht = 0;
        for (String id : repository.abgelaufeneOhneProtokoll(grenze)) {
            try {
                if (repository.loeschen(id)) {
                    verzeichnisLoeschen(Path.of(datenPfad, "runs", id));
                    geloescht++;
                }
            } catch (IOException | RuntimeException e) {
                LOG.warnf(e, "Lauf %s nicht gelöscht, nächster Versuch bei der nächsten Bereinigung", id);
            }
        }
        return geloescht;
    }

    private static void verzeichnisLoeschen(Path wurzel) throws IOException {
        if (!Files.exists(wurzel, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        try (Stream<Path> baum = Files.walk(wurzel)) {
            for (Path p : (Iterable<Path>) baum.sorted(Comparator.reverseOrder())::iterator) {
                Files.delete(p);
            }
        }
    }
}
