package com.echoton.basis.paket;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Modul-Seam-Test am Paket-Loader, siehe README "Test-Konventionen". */
class PaketLoaderTest {

    @TempDir
    Path paket;

    private final PaketLoader loader = new PaketLoader();

    private void manifest(String inhalt) throws IOException {
        Files.writeString(paket.resolve("manifest.yaml"), inhalt);
    }

    private void text(String pfad, String inhalt) throws IOException {
        Path datei = paket.resolve(pfad);
        Files.createDirectories(datei.getParent());
        Files.writeString(datei, inhalt);
    }

    private static final String KOPF = "paket:\n  name: p\n  version: 1.0.0\n";

    private String szenario(String zeilen) {
        return KOPF + "szenarien:\n  - id: s1\n" + zeilen;
    }

    private void fehlerMit(String erwartet) {
        PaketFehler fehler = assertThrows(PaketFehler.class, () -> loader.laden(paket));
        assertTrue(fehler.getMessage().contains(erwartet),
                "Meldung war: " + fehler.getMessage());
    }

    @Test
    void ladetSzenarienMitPfadTagsUndText() throws IOException {
        manifest(szenario("""
                    titel: Erster
                    pfad: [A, B, C]
                    tags: [smoke]
                    text: texte/s1.md
                    spec: specs/s1.spec.ts
                """));
        text("texte/s1.md", "Beschreibung");
        text("specs/s1.spec.ts", "// code");

        Testpaket geladen = loader.laden(paket);

        assertEquals("p", geladen.name());
        assertEquals("1.0.0", geladen.version());
        assertEquals(List.of(new Szenario("s1", "Erster", List.of("A", "B", "C"), List.of("smoke"),
                "Beschreibung", "specs/s1.spec.ts", null, true)), geladen.szenarien());
    }

    @Test
    void specIstOptional() throws IOException {
        manifest(szenario("    titel: T\n    pfad: [A]\n    text: t.md\n"));
        text("t.md", "x");
        assertEquals(null, loader.laden(paket).szenarien().get(0).spec());
    }

    @Test
    void fehlendeSpecDateiWirdGemeldet() throws IOException {
        manifest(szenario("    titel: T\n    pfad: [A]\n    text: t.md\n    spec: weg.spec.ts\n"));
        text("t.md", "x");
        fehlerMit("Code-Datei 'weg.spec.ts' nicht gefunden");
    }

    @Test
    void specAusserhalbDesPaketsWirdAbgelehnt() throws IOException {
        manifest(szenario("    titel: T\n    pfad: [A]\n    text: t.md\n    spec: ../x.spec.ts\n"));
        text("t.md", "x");
        fehlerMit("außerhalb des Pakets");
    }

    @Test
    void leereSzenarienlisteIstGueltig() throws IOException {
        manifest(KOPF + "szenarien: []\n");
        assertTrue(loader.laden(paket).szenarien().isEmpty());
    }

    @Test
    void fehlendesManifestWirdGemeldet() {
        fehlerMit("manifest.yaml fehlt");
    }

    @Test
    void kaputtesYamlWirdGemeldet() throws IOException {
        manifest("paket: [unklar\n");
        fehlerMit("Manifest ungültig");
    }

    @Test
    void fehlenderPaketnameWirdGemeldet() throws IOException {
        manifest("paket:\n  version: 1\nszenarien: []\n");
        fehlerMit("paket.name");
    }

    @Test
    void fehlendeSzenarienlisteWirdGemeldet() throws IOException {
        manifest(KOPF);
        fehlerMit("'szenarien' muss eine Liste sein");
    }

    @Test
    void fehlenderTitelWirdMitSzenarioIdGemeldet() throws IOException {
        manifest(szenario("    pfad: [A]\n    text: t.md\n"));
        fehlerMit("Szenario 's1': titel");
    }

    @Test
    void leererTitelAlsNullWirdGemeldet() throws IOException {
        manifest(szenario("    titel: null\n    pfad: [A]\n    text: t.md\n"));
        fehlerMit("Szenario 's1': titel");
    }

    @Test
    void fehlenderPfadWirdGemeldet() throws IOException {
        manifest(szenario("    titel: T\n    text: t.md\n"));
        fehlerMit("Szenario 's1': pfad");
    }

    @Test
    void leererPfadWirdGemeldet() throws IOException {
        manifest(szenario("    titel: T\n    pfad: []\n    text: t.md\n"));
        fehlerMit("darf nicht leer sein");
    }

    @Test
    void fehlendeTextdateiWirdGemeldet() throws IOException {
        manifest(szenario("    titel: T\n    pfad: [A]\n    text: weg.md\n"));
        fehlerMit("Textdatei 'weg.md' nicht gefunden");
    }

    @Test
    void textdateiAusserhalbDesPaketsWirdAbgelehnt() throws IOException {
        manifest(szenario("    titel: T\n    pfad: [A]\n    text: ../geheim.md\n"));
        fehlerMit("außerhalb des Pakets");
    }

    @Test
    void zeitlimitMinutenWirdAusDemManifestGelesen() throws IOException {
        manifest(szenario("    titel: T\n    pfad: [A]\n    text: t.md\n    zeitlimitMinuten: 25\n"));
        text("t.md", "x");
        assertEquals(25, loader.laden(paket).szenarien().get(0).zeitlimitMinuten());
    }

    @Test
    void zeitlimitMinutenIstOptional() throws IOException {
        manifest(szenario("    titel: T\n    pfad: [A]\n    text: t.md\n"));
        text("t.md", "x");
        assertEquals(null, loader.laden(paket).szenarien().get(0).zeitlimitMinuten());
    }

    @Test
    void ungueltigesZeitlimitWirdGemeldet() throws IOException {
        text("t.md", "x");
        for (String wert : new String[] {"0", "-3", "zehn", "1.5"}) {
            manifest(szenario("    titel: T\n    pfad: [A]\n    text: t.md\n    zeitlimitMinuten: " + wert + "\n"));
            fehlerMit("Szenario 's1': zeitlimitMinuten");
        }
    }

    @Test
    void datenModusIstStandardmaessigAngeboten() throws IOException {
        manifest(szenario("    titel: T\n    pfad: [A]\n    text: t.md\n"));
        text("t.md", "x");
        assertEquals(true, loader.laden(paket).szenarien().get(0).datenModus());
    }

    @Test
    void datenModusFalseSchaltetDenDatenModusAb() throws IOException {
        manifest(szenario("    titel: T\n    pfad: [A]\n    text: t.md\n    datenModus: false\n"));
        text("t.md", "x");
        assertEquals(false, loader.laden(paket).szenarien().get(0).datenModus());
    }

    @Test
    void ungueltigerDatenModusWirdGemeldet() throws IOException {
        text("t.md", "x");
        for (String wert : new String[] {"nein", "0", "[]"}) {
            manifest(szenario("    titel: T\n    pfad: [A]\n    text: t.md\n    datenModus: " + wert + "\n"));
            fehlerMit("Szenario 's1': datenModus");
        }
    }

    @Test
    void doppelteIdWirdGemeldet() throws IOException {
        manifest(KOPF + """
                szenarien:
                  - {id: s1, titel: T, pfad: [A], text: t.md}
                  - {id: s1, titel: U, pfad: [A], text: t.md}
                """);
        text("t.md", "x");
        fehlerMit("doppelt");
    }
}
