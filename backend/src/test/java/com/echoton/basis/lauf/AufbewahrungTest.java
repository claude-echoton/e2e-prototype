package com.echoton.basis.lauf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.echoton.basis.konfiguration.Konfiguration;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.junit.jupiter.api.Test;

@QuarkusTest
class AufbewahrungTest {

    @Inject
    Aufbewahrung aufbewahrung;
    @Inject
    LaufRepository laeufe;
    @Inject
    ProtokollRepository protokoll;
    @Inject
    Konfiguration konfiguration;
    @Inject
    ObjectMapper json;

    @ConfigProperty(name = "basis.daten.pfad")
    String datenPfad;

    private String beendeterLauf(Duration alter, LaufStatus status) throws Exception {
        String id = UUID.randomUUID().toString();
        Instant ende = Instant.now().minus(alter);
        laeufe.anlegen(new Lauf(id, "antrag-anlegen", "abc", "1.2.3", null, false, LaufStatus.WARTEND, null, null,
                ende.minusSeconds(5), null, null));
        laeufe.ereignisAnhaengen(id, ende, "status", "{}");
        if (status.beendet()) {
            laeufe.abschliessen(id, status, null, null, ende);
        }
        Path dir = Path.of(datenPfad, "runs", id);
        Files.createDirectories(dir.resolve("trace"));
        Files.writeString(dir.resolve("trace/report.txt"), "x");
        return id;
    }

    private Path laufDir(String id) {
        return Path.of(datenPfad, "runs", id);
    }

    @Test
    void retentionKommtAusDerKonfiguration() {
        assertEquals(14, konfiguration.retentionTage());
    }

    @Test
    void alterLaufUndSeineDateienWerdenGeloescht() throws Exception {
        String alt = beendeterLauf(Duration.ofDays(15), LaufStatus.BESTANDEN);

        assertTrue(aufbewahrung.bereinigen(Instant.now()) >= 1);

        assertTrue(laeufe.laden(alt).isEmpty());
        assertTrue(laeufe.ereignisseNach(alt, 0).isEmpty());
        assertFalse(Files.exists(laufDir(alt)));
    }

    @Test
    void juengererLaufBleibt() throws Exception {
        String neu = beendeterLauf(Duration.ofDays(13), LaufStatus.FEHLGESCHLAGEN);

        aufbewahrung.bereinigen(Instant.now());

        assertTrue(laeufe.laden(neu).isPresent());
        assertTrue(Files.exists(laufDir(neu)));
    }

    @Test
    void offenerLaufWirdNieGeloescht() throws Exception {
        String laeuft = beendeterLauf(Duration.ofDays(60), LaufStatus.LAEUFT);

        aufbewahrung.bereinigen(Instant.now());

        assertTrue(laeufe.laden(laeuft).isPresent());
        assertTrue(Files.exists(laufDir(laeuft)));
    }

    @Test
    void laufMitUndoEintraegenBleibtErhalten() throws Exception {
        String offen = beendeterLauf(Duration.ofDays(90), LaufStatus.BESTANDEN);
        protokoll.anhaengen(offen, "antrag", "4711", "undo/antrag.ts", json.createObjectNode(), Instant.now());

        aufbewahrung.bereinigen(Instant.now());

        assertTrue(laeufe.laden(offen).isPresent());
        assertEquals(1, protokoll.laden(offen).size());
        assertTrue(Files.exists(laufDir(offen)));
    }

    @Test
    void laufMitErledigtemOderVerworfenemProtokollWirdNachAblaufGeloescht() throws Exception {
        String erledigt = beendeterLauf(Duration.ofDays(90), LaufStatus.BESTANDEN);
        protokoll.anhaengen(erledigt, "antrag", "1", "h", json.createObjectNode(), Instant.now());
        protokoll.ergebnisSetzen(erledigt, 1, UndoStatus.UEBERSPRUNGEN, "Zustand weicht ab", Instant.now());
        String verworfen = beendeterLauf(Duration.ofDays(90), LaufStatus.FEHLGESCHLAGEN);
        protokoll.anhaengen(verworfen, "antrag", "2", "h", json.createObjectNode(), Instant.now());
        protokoll.verwerfen(verworfen, Instant.now());
        String fehlgeschlagen = beendeterLauf(Duration.ofDays(90), LaufStatus.BESTANDEN);
        protokoll.anhaengen(fehlgeschlagen, "antrag", "3", "h", json.createObjectNode(), Instant.now());
        protokoll.ergebnisSetzen(fehlgeschlagen, 1, UndoStatus.FEHLGESCHLAGEN, "kaputt", Instant.now());

        aufbewahrung.bereinigen(Instant.now());

        assertTrue(laeufe.laden(erledigt).isEmpty());
        assertTrue(protokoll.laden(erledigt).isEmpty());
        assertTrue(laeufe.laden(verworfen).isEmpty());
        // Ein fehlgeschlagener Gegenschritt ist noch offen und bleibt
        assertTrue(laeufe.laden(fehlgeschlagen).isPresent());
        assertEquals(1, protokoll.laden(fehlgeschlagen).size());
    }

    @Test
    void loeschenPruefstUndoEintraegeErneut() throws Exception {
        String id = beendeterLauf(Duration.ofDays(90), LaufStatus.BESTANDEN);
        protokoll.anhaengen(id, "antrag", "1", "h", json.createObjectNode(), Instant.now());

        assertFalse(laeufe.loeschen(id));
        assertTrue(laeufe.laden(id).isPresent());
    }

    @Test
    void fehlendesDateiverzeichnisIstKeinFehler() throws Exception {
        String id = beendeterLauf(Duration.ofDays(20), LaufStatus.BESTANDEN);
        Files.delete(laufDir(id).resolve("trace/report.txt"));
        Files.delete(laufDir(id).resolve("trace"));
        Files.delete(laufDir(id));

        aufbewahrung.bereinigen(Instant.now());

        assertTrue(laeufe.laden(id).isEmpty());
    }
}
