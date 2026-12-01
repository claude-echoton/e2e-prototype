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

    private static final String KOPF = "package:\n  name: p\n  version: 1.0.0\nruntime: \">=0.1.0 <1.0.0\"\n";
    private static final String RUNTIME = "0.1.0";

    private String szenario(String zeilen) {
        return KOPF + "scenarios:\n  - id: s1\n" + zeilen;
    }

    private void fehlerMit(String erwartet) {
        PaketFehler fehler = assertThrows(PaketFehler.class, () -> loader.laden(paket, RUNTIME));
        assertTrue(fehler.getMessage().contains(erwartet),
                "Meldung war: " + fehler.getMessage());
    }

    @Test
    void ladetSzenarienMitPfadTagsUndText() throws IOException {
        manifest(szenario("""
                    title: Erster
                    path: [A, B, C]
                    tags: [smoke]
                    text: texts/s1.md
                    spec: specs/s1.spec.ts
                """));
        text("texts/s1.md", "Beschreibung");
        text("specs/s1.spec.ts", "// code");

        Testpaket geladen = loader.laden(paket, RUNTIME);

        assertEquals("p", geladen.name());
        assertEquals("1.0.0", geladen.version());
        assertEquals(List.of(new Szenario("s1", "Erster", List.of("A", "B", "C"), List.of("smoke"),
                "Beschreibung", "specs/s1.spec.ts", null, true, Reversibilitaet.NICHT_MOEGLICH,
                Voraussetzungen.KEINE, Freigabe.RELEASED, null, false)), geladen.szenarien());
        assertEquals(">=0.1.0 <1.0.0", geladen.runtime());
    }

    @Test
    void specIstOptional() throws IOException {
        manifest(szenario("    title: T\n    path: [A]\n    text: t.md\n"));
        text("t.md", "x");
        assertEquals(null, loader.laden(paket, RUNTIME).szenarien().get(0).spec());
    }

    @Test
    void fehlendeSpecDateiWirdGemeldet() throws IOException {
        manifest(szenario("    title: T\n    path: [A]\n    text: t.md\n    spec: weg.spec.ts\n"));
        text("t.md", "x");
        fehlerMit("Code-Datei 'weg.spec.ts' nicht gefunden");
    }

    @Test
    void specAusserhalbDesPaketsWirdAbgelehnt() throws IOException {
        manifest(szenario("    title: T\n    path: [A]\n    text: t.md\n    spec: ../x.spec.ts\n"));
        text("t.md", "x");
        fehlerMit("außerhalb des Pakets");
    }

    @Test
    void leereSzenarienlisteIstGueltig() throws IOException {
        manifest(KOPF + "scenarios: []\n");
        assertTrue(loader.laden(paket, RUNTIME).szenarien().isEmpty());
    }

    @Test
    void fehlendesManifestWirdGemeldet() {
        fehlerMit("manifest.yaml fehlt");
    }

    @Test
    void kaputtesYamlWirdGemeldet() throws IOException {
        manifest("package: [unklar\n");
        fehlerMit("Manifest ungültig");
    }

    @Test
    void fehlenderPaketnameWirdGemeldet() throws IOException {
        manifest("package:\n  version: 1\nscenarios: []\n");
        fehlerMit("package.name");
    }

    @Test
    void fehlendeSzenarienlisteWirdGemeldet() throws IOException {
        manifest(KOPF);
        fehlerMit("'scenarios' muss eine Liste sein");
    }

    @Test
    void fehlenderTitelWirdMitSzenarioIdGemeldet() throws IOException {
        manifest(szenario("    path: [A]\n    text: t.md\n"));
        fehlerMit("Szenario 's1': title");
    }

    @Test
    void leererTitelAlsNullWirdGemeldet() throws IOException {
        manifest(szenario("    title: null\n    path: [A]\n    text: t.md\n"));
        fehlerMit("Szenario 's1': title");
    }

    @Test
    void fehlenderPfadWirdGemeldet() throws IOException {
        manifest(szenario("    title: T\n    text: t.md\n"));
        fehlerMit("Szenario 's1': path");
    }

    @Test
    void leererPfadWirdGemeldet() throws IOException {
        manifest(szenario("    title: T\n    path: []\n    text: t.md\n"));
        fehlerMit("darf nicht leer sein");
    }

    @Test
    void fehlendeTextdateiWirdGemeldet() throws IOException {
        manifest(szenario("    title: T\n    path: [A]\n    text: weg.md\n"));
        fehlerMit("Textdatei 'weg.md' nicht gefunden");
    }

    @Test
    void textdateiAusserhalbDesPaketsWirdAbgelehnt() throws IOException {
        manifest(szenario("    title: T\n    path: [A]\n    text: ../geheim.md\n"));
        fehlerMit("außerhalb des Pakets");
    }

    @Test
    void zeitlimitMinutenWirdAusDemManifestGelesen() throws IOException {
        manifest(szenario("    title: T\n    path: [A]\n    text: t.md\n    timeLimitMinutes: 25\n"));
        text("t.md", "x");
        assertEquals(25, loader.laden(paket, RUNTIME).szenarien().get(0).timeLimitMinutes());
    }

    @Test
    void zeitlimitMinutenIstOptional() throws IOException {
        manifest(szenario("    title: T\n    path: [A]\n    text: t.md\n"));
        text("t.md", "x");
        assertEquals(null, loader.laden(paket, RUNTIME).szenarien().get(0).timeLimitMinutes());
    }

    @Test
    void ungueltigesZeitlimitWirdGemeldet() throws IOException {
        text("t.md", "x");
        for (String wert : new String[] {"0", "-3", "zehn", "1.5"}) {
            manifest(szenario("    title: T\n    path: [A]\n    text: t.md\n    timeLimitMinutes: " + wert + "\n"));
            fehlerMit("Szenario 's1': timeLimitMinutes");
        }
    }

    @Test
    void datenModusIstStandardmaessigAngeboten() throws IOException {
        manifest(szenario("    title: T\n    path: [A]\n    text: t.md\n"));
        text("t.md", "x");
        assertEquals(true, loader.laden(paket, RUNTIME).szenarien().get(0).dataMode());
    }

    @Test
    void datenModusFalseSchaltetDenDatenModusAb() throws IOException {
        manifest(szenario("    title: T\n    path: [A]\n    text: t.md\n    dataMode: false\n"));
        text("t.md", "x");
        assertEquals(false, loader.laden(paket, RUNTIME).szenarien().get(0).dataMode());
    }

    @Test
    void ungueltigerDatenModusWirdGemeldet() throws IOException {
        text("t.md", "x");
        for (String wert : new String[] {"nein", "0", "[]"}) {
            manifest(szenario("    title: T\n    path: [A]\n    text: t.md\n    dataMode: " + wert + "\n"));
            fehlerMit("Szenario 's1': dataMode");
        }
    }

    @Test
    void doppelteIdWirdGemeldet() throws IOException {
        manifest(KOPF + """
                scenarios:
                  - {id: s1, title: T, path: [A], text: t.md}
                  - {id: s1, title: U, path: [A], text: t.md}
                """);
        text("t.md", "x");
        fehlerMit("doppelt");
    }

    private void ein(String zeilen) throws IOException {
        manifest(szenario("    title: T\n    path: [A]\n    text: t.md\n" + zeilen));
        text("t.md", "Der Text\n");
    }

    @Test
    void freigabeStandardIstReleased() throws IOException {
        ein("");
        assertEquals(Freigabe.RELEASED, loader.laden(paket, RUNTIME).szenarien().get(0).status());
    }

    @Test
    void draftWirdGelesen() throws IOException {
        ein("    status: draft\n");
        assertEquals(Freigabe.DRAFT, loader.laden(paket, RUNTIME).szenarien().get(0).status());
    }

    @Test
    void unbekannterStatusWirdAbgelehnt() throws IOException {
        ein("    status: fertig\n");
        fehlerMit("status muss 'released' oder 'draft' sein");
    }

    @Test
    void nichtTextlicherStatusWirdAbgelehnt() throws IOException {
        ein("    status: [draft]\n");
        fehlerMit("status muss 'released' oder 'draft' sein");
    }

    @Test
    void runtimeFehltImManifest() throws IOException {
        manifest("package:\n  name: p\n  version: 1.0.0\nscenarios: []\n");
        fehlerMit("Pflichtfeld 'runtime' fehlt");
    }

    @Test
    void inkompatiblesPaketWirdAbgelehnt() throws IOException {
        manifest("package:\n  name: p\n  version: 1.0.0\nruntime: \">=2.0.0 <3.0.0\"\nscenarios: []\n");
        fehlerMit("verlangt Runtime '>=2.0.0 <3.0.0', die Basis liefert 0.1.0");
    }

    @Test
    void obereGrenzeDerSpanneIstAusgeschlossen() throws IOException {
        manifest("package:\n  name: p\n  version: 1.0.0\nruntime: \">=0.1.0 <1.0.0\"\nscenarios: []\n");
        assertThrows(PaketFehler.class, () -> loader.laden(paket, "1.0.0"));
        assertEquals("p", loader.laden(paket, "0.9.9").name());
    }

    @Test
    void unlesbareSpanneWirdGemeldet() throws IOException {
        manifest("package:\n  name: p\n  version: 1.0.0\nruntime: \"neuer\"\nscenarios: []\n");
        fehlerMit("'runtime' ist keine lesbare Versionsspanne");
    }

    @Test
    void textHashPasstZumText() throws IOException {
        ein("    textHash: " + Textversion.kurzhash("Der Text\n") + "\n");
        Szenario s = loader.laden(paket, RUNTIME).szenarien().get(0);
        assertEquals(false, s.outdated());
        assertEquals(Textversion.kurzhash("Der Text\n"), s.textHash());
    }

    @Test
    void vollerHashUndGrossbuchstabenSindGueltig() throws IOException {
        ein("    textHash: " + Textversion.hash("Der Text\n").toUpperCase() + "\n");
        assertEquals(false, loader.laden(paket, RUNTIME).szenarien().get(0).outdated());
    }

    @Test
    void geaenderterTextMachtDenCodeVeraltet() throws IOException {
        ein("    textHash: " + Textversion.kurzhash("Der Text\n") + "\n");
        text("t.md", "Der geänderte Text\n");
        assertEquals(true, loader.laden(paket, RUNTIME).szenarien().get(0).outdated());
    }

    @Test
    void ohneTextHashIstNichtsVeraltet() throws IOException {
        ein("");
        Szenario s = loader.laden(paket, RUNTIME).szenarien().get(0);
        assertEquals(false, s.outdated());
        assertEquals(null, s.textHash());
    }

    @Test
    void ungueltigerTextHashWirdAbgelehnt() throws IOException {
        ein("    textHash: zu-kurz\n");
        fehlerMit("textHash muss ein Hex-Hash des Szenariotexts sein");
    }

    @Test
    void nichtTextlicherTextHashWirdAbgelehnt() throws IOException {
        ein("    textHash: 123456789012\n");
        // YAML liest die Zahl als Zahl, nicht als Text
        fehlerMit("textHash muss ein Hex-Hash des Szenariotexts sein");
    }

    @Test
    void reversibilitaetWirdGelesenUndIstOhneAngabeNichtMoeglich() throws IOException {
        text("t.md", "x");
        manifest(szenario("    title: T\n    path: [A]\n    text: t.md\n"));
        assertEquals(Reversibilitaet.NICHT_MOEGLICH, loader.laden(paket, RUNTIME).szenarien().get(0).reversibility());
        for (Reversibilitaet r : Reversibilitaet.values()) {
            manifest(szenario("    title: T\n    path: [A]\n    text: t.md\n    reversibility: " + r.wert() + "\n"));
            assertEquals(r, loader.laden(paket, RUNTIME).szenarien().get(0).reversibility());
        }
    }

    @Test
    void ungueltigeReversibilitaetWirdGemeldet() throws IOException {
        text("t.md", "x");
        for (String wert : new String[] {"vielleicht", "[a]", "1"}) {
            manifest(szenario("    title: T\n    path: [A]\n    text: t.md\n    reversibility: " + wert + "\n"));
            fehlerMit("Szenario 's1': reversibility");
        }
    }

    @Test
    void voraussetzungenWerdenGelesen() throws IOException {
        text("t.md", "x");
        manifest(szenario("""
                    title: T
                    path: [A]
                    text: t.md
                    prerequisites:
                      personas: [antragsteller]
                      masterData: [kundenstamm, mandant]
                      database: true
                """));
        assertEquals(new Voraussetzungen(List.of("antragsteller"), List.of("kundenstamm", "mandant"), true),
                loader.laden(paket, RUNTIME).szenarien().get(0).prerequisites());
    }

    @Test
    void teilweiseVoraussetzungenWerdenMitDefaultsErgaenzt() throws IOException {
        text("t.md", "x");
        manifest(szenario("    title: T\n    path: [A]\n    text: t.md\n    prerequisites:\n      masterData: [x]\n"));
        assertEquals(new Voraussetzungen(List.of(), List.of("x"), false),
                loader.laden(paket, RUNTIME).szenarien().get(0).prerequisites());
    }

    @Test
    void ungueltigeVoraussetzungenWerdenGemeldet() throws IOException {
        text("t.md", "x");
        String kopf = "    title: T\n    path: [A]\n    text: t.md\n    prerequisites:";
        manifest(szenario(kopf + " [a]\n"));
        fehlerMit("prerequisites muss eine Map sein");
        manifest(szenario(kopf + "\n      database: ja\n"));
        fehlerMit("prerequisites.database muss true oder false sein");
        manifest(szenario(kopf + "\n      personas: a\n"));
        fehlerMit("prerequisites.personas' muss eine Liste sein");
        manifest(szenario(kopf + "\n      masterData: ['']\n"));
        fehlerMit("prerequisites.masterData' enthält einen leeren Eintrag");
    }
}
