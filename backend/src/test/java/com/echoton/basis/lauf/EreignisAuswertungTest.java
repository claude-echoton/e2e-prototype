package com.echoton.basis.lauf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Modul-Seam-Test an der Ereignis-Auswertung; der Vertragstest liest dieselben Fixtures wie die Runtime. */
class EreignisAuswertungTest {

    private static final String VERTRAG = "../contract/v1/";

    private static Ereignis ereignis(String zeile) {
        return EreignisAuswertung.lesen(zeile).orElseThrow();
    }

    private static final Ereignis ENDE_OK = ereignis("{\"basis\":1,\"typ\":\"ende\",\"status\":\"bestanden\"}");
    private static final Ereignis ENDE_ASSERTION = ereignis("{\"basis\":1,\"typ\":\"ende\",\"status\":\"fehlgeschlagen\","
            + "\"fehler\":{\"klasse\":\"assertion\",\"nachricht\":\"Status weicht ab\"}}");

    @Test
    void vertragFixtureEnthaeltNurGueltigeEreignisseUndEndetMitAssertion() throws IOException {
        List<String> zeilen = Files.readAllLines(Path.of(VERTRAG + "reporter-ereignisse.jsonl"));

        List<Ereignis> ereignisse = zeilen.stream().map(EreignisAuswertungTest::ereignis).toList();

        assertEquals("start", ereignisse.get(0).typ());
        assertEquals("schritt", ereignisse.get(1).typ());
        EreignisAuswertung.Ergebnis ergebnis = EreignisAuswertung.abschliessen(
                ereignisse.get(ereignisse.size() - 1), 1, false, null);
        assertEquals(LaufStatus.FEHLGESCHLAGEN, ergebnis.status());
        assertEquals(Fehlerklasse.ASSERTION, ergebnis.klasse());
        assertEquals("<nachricht>", ergebnis.meldung());
    }

    @Test
    void vertragFixtureDesLoopbackBodysIstGueltig() throws IOException {
        Ereignis e = EreignisAuswertung.lesenStreng(Files.readString(Path.of(VERTRAG + "loopback-schritt.json")));
        assertEquals("schritt", e.typ());
        assertEquals("Antrag anlegen", e.text("name"));
    }

    @Test
    void vertragFixtureDesUndoErgebnissesIstGueltig() throws IOException {
        Ereignis e = EreignisAuswertung.lesenStreng(Files.readString(Path.of(VERTRAG + "loopback-undo-ergebnis.json")));
        assertEquals("undo-ergebnis", e.typ());
        assertEquals("uebersprungen", e.text("status"));
        assertEquals(1, e.json().path("nr").asInt());
    }

    @Test
    void undoErgebnisBrauchtNummerUndBekanntenStatus() {
        for (String body : new String[] { "{\"basis\":1,\"typ\":\"undo-ergebnis\",\"status\":\"zurueckgebaut\"}",
                "{\"basis\":1,\"typ\":\"undo-ergebnis\",\"nr\":1}",
                "{\"basis\":1,\"typ\":\"undo-ergebnis\",\"nr\":1,\"status\":\"kaputt\"}",
                "{\"basis\":1,\"typ\":\"undo-ergebnis\",\"nr\":\"1\",\"status\":\"fehlgeschlagen\"}" }) {
            assertThrows(EreignisFehler.class, () -> EreignisAuswertung.lesenStreng(body), body);
        }
    }

    @Test
    void vertragFixtureDesErgebnisBodysIstGueltig() throws IOException {
        Ereignis e = EreignisAuswertung.lesenStreng(Files.readString(Path.of(VERTRAG + "loopback-ergebnis.json")));

        assertEquals("ergebnis", e.typ());
        assertEquals("link", e.text("art"));
        assertEquals("https://app.example/antraege/4711", e.text("wert"));
    }

    @Test
    void ergebnisBrauchtGueltigeArtNameUndWert() {
        for (String ungueltig : List.of(
                "{\"basis\":1,\"typ\":\"ergebnis\",\"name\":\"a\",\"wert\":\"b\"}",
                "{\"basis\":1,\"typ\":\"ergebnis\",\"art\":\"geheim\",\"name\":\"a\",\"wert\":\"b\"}",
                "{\"basis\":1,\"typ\":\"ergebnis\",\"art\":\"id\",\"name\":\" \",\"wert\":\"b\"}",
                "{\"basis\":1,\"typ\":\"ergebnis\",\"art\":\"id\",\"name\":\"a\"}",
                "{\"basis\":1,\"typ\":\"ergebnis\",\"art\":\"id\",\"name\":\"a\",\"wert\":5}",
                "{\"basis\":1,\"typ\":\"ergebnis\",\"art\":\"id\",\"name\":\"a\",\"wert\":\"" + "x".repeat(501) + "\"}",
                "{\"basis\":1,\"typ\":\"ergebnis\",\"art\":\"link\",\"name\":\"a\",\"wert\":\"javascript:alert(1)\"}")) {
            assertThrows(EreignisFehler.class, () -> EreignisAuswertung.lesenStreng(ungueltig), ungueltig);
        }
        for (String art : List.of("id", "login")) {
            EreignisAuswertung.lesenStreng("{\"basis\":1,\"typ\":\"ergebnis\",\"art\":\"" + art
                    + "\",\"name\":\"a\",\"wert\":\"b\"}");
        }
    }

    @Test
    void freieAusgabenSindKeineEreignisse() {
        assertTrue(EreignisAuswertung.lesen("Hallo Welt").isEmpty());
        assertTrue(EreignisAuswertung.lesen("{\"anderes\":true}").isEmpty());
        assertTrue(EreignisAuswertung.lesen("{kaputt").isEmpty());
        assertTrue(EreignisAuswertung.lesen("").isEmpty());
    }

    @Test
    void andereVersionWirdAbgelehnt() {
        EreignisFehler fehler = assertThrows(EreignisFehler.class,
                () -> EreignisAuswertung.lesen("{\"basis\":2,\"typ\":\"start\"}"));
        assertTrue(fehler.getMessage().contains("Version"));
    }

    @Test
    void unbekannterTypUndUnvollstaendigeEreignisseWerdenAbgelehnt() {
        assertThrows(EreignisFehler.class, () -> EreignisAuswertung.lesen("{\"basis\":1,\"typ\":\"unbekannt\"}"));
        assertThrows(EreignisFehler.class, () -> EreignisAuswertung.lesen("{\"basis\":1,\"typ\":\"schritt\"}"));
        assertThrows(EreignisFehler.class,
                () -> EreignisAuswertung.lesen("{\"basis\":1,\"typ\":\"ende\",\"status\":\"fehlgeschlagen\"}"));
        assertThrows(EreignisFehler.class, () -> EreignisAuswertung.lesenStreng("[]"));
        assertThrows(EreignisFehler.class, () -> EreignisAuswertung.lesenStreng("kein json"));
    }

    @Test
    void bestandenerLaufHatKeineFehlerklasse() {
        EreignisAuswertung.Ergebnis e = EreignisAuswertung.abschliessen(ENDE_OK, 0, false, null);
        assertEquals(LaufStatus.BESTANDEN, e.status());
        assertNull(e.klasse());
    }

    @Test
    void fehlerklasseKommtAusDemEndeEreignis() {
        assertEquals(Fehlerklasse.ASSERTION, EreignisAuswertung.abschliessen(ENDE_ASSERTION, 1, false, null).klasse());
    }

    @Test
    void zeitlimitIstUmgebungsfehlerAuchMitEndeEreignis() {
        EreignisAuswertung.Ergebnis e = EreignisAuswertung.abschliessen(null, null, true, null);
        assertEquals(Fehlerklasse.UMGEBUNG, e.klasse());
        assertEquals("Zeitlimit überschritten", e.meldung());
    }

    @Test
    void prozessOhneEndeEreignisIstToolFehler() {
        EreignisAuswertung.Ergebnis abgestuerzt = EreignisAuswertung.abschliessen(null, 3, false, null);
        assertEquals(Fehlerklasse.TOOL, abgestuerzt.klasse());
        assertTrue(abgestuerzt.meldung().contains("Exit-Code 3"));
        assertEquals(Fehlerklasse.TOOL, EreignisAuswertung.abschliessen(null, 0, false, null).klasse());
    }

    @Test
    void bestandenMitFehlerExitCodeIstToolFehler() {
        assertEquals(LaufStatus.FEHLGESCHLAGEN, EreignisAuswertung.abschliessen(ENDE_OK, 1, false, null).status());
    }

    @Test
    void protokollverletzungIstToolFehler() {
        EreignisAuswertung.Ergebnis e = EreignisAuswertung.abschliessen(ENDE_OK, 0, false, "Version");
        assertEquals(Fehlerklasse.TOOL, e.klasse());
        assertTrue(e.meldung().contains("Version"));
    }
}
