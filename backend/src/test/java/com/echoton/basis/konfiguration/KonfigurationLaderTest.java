package com.echoton.basis.konfiguration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Modul-Seam-Test, siehe README "Test-Konventionen". */
class KonfigurationLaderTest {

    private static final Map<String, String> ENV = Map.of(
            "BASIS_USER", "tester",
            "BASIS_PASS", "geheim-basic",
            "PW_ANTRAG", "geheim-persona");

    private static final String GUELTIG = """
            appUrl: https://app.example/portal
            idpUrl: https://idp.example/realms/kunde
            allowlist:
              - https://app.example
              - https://idp.example/realms/kunde
            basicAuth:
              benutzerRef: env:BASIS_USER
              passwortRef: env:BASIS_PASS
            personas:
              - name: antragsteller
                rolle: Antragsteller
                benutzername: a.muster
                passwortRef: env:PW_ANTRAG
            """;

    @TempDir
    Path tmp;

    private SecretQuelle secrets() {
        return new SecretQuelle(ENV, tmp);
    }

    private String fehlerVon(String yaml) {
        return assertThrows(KonfigurationException.class, () -> KonfigurationLader.parsen(yaml, secrets()))
                .getMessage();
    }

    @Test
    void gueltigeKonfigurationWirdMitDefaultsGeladen() {
        Konfiguration k = KonfigurationLader.parsen(GUELTIG, secrets());

        assertEquals("https://app.example/portal", k.appUrl().toString());
        assertEquals(30, k.retentionTage());
        assertEquals(10, k.szenarioZeitlimitMinuten());
        assertFalse(k.draftSichtbar());
        assertTrue(k.artefakteAufzeichnen());
        assertEquals(null, k.supportEmail());
        assertEquals("geheim-persona", k.personas().get(0).passwort());
        assertEquals("geheim-basic", k.basicAuth().passwort());
    }

    @Test
    void werteAusDerYamlUeberschreibenDefaults() {
        Konfiguration k = KonfigurationLader.parsen(
                GUELTIG + "retentionTage: 7\nszenarioZeitlimitMinuten: 25\ndraftSichtbar: true\n", secrets());

        assertEquals(7, k.retentionTage());
        assertEquals(25, k.szenarioZeitlimitMinuten());
        assertTrue(k.draftSichtbar());
    }

    @Test
    void dockerSecretDateiWirdAlsSecretGelesen() throws Exception {
        Files.writeString(tmp.resolve("persona-pw"), "aus-datei\n");
        String yaml = GUELTIG.replace("env:PW_ANTRAG", "secret:persona-pw");

        Konfiguration k = KonfigurationLader.parsen(yaml, secrets());

        assertEquals("aus-datei", k.personas().get(0).passwort());
    }

    @Test
    void appUrlAusserhalbDerAllowlistVerweigertDenStart() {
        String meldung = fehlerVon(GUELTIG.replace("appUrl: https://app.example/portal",
                "appUrl: https://fremd.example/portal"));

        assertTrue(meldung.contains("appUrl https://fremd.example/portal steht nicht in der Allowlist"), meldung);
    }

    @Test
    void idpUrlAusserhalbDerAllowlistVerweigertDenStart() {
        String meldung = fehlerVon(GUELTIG.replace("idpUrl: https://idp.example/realms/kunde",
                "idpUrl: https://idp.example/realms/anderer"));

        assertTrue(meldung.contains("idpUrl"), meldung);
        assertTrue(meldung.contains("Allowlist"), meldung);
    }

    @Test
    void allowlistVergleichtSchemaHostUndPortNichtNurPraefix() {
        String meldung = fehlerVon(GUELTIG.replace("appUrl: https://app.example/portal",
                "appUrl: https://app.example.evil.test/portal"));
        assertTrue(meldung.contains("Allowlist"), meldung);

        String anderesSchema = fehlerVon(GUELTIG.replace("appUrl: https://app.example/portal",
                "appUrl: http://app.example/portal"));
        assertTrue(anderesSchema.contains("Allowlist"), anderesSchema);

        String anderePort = fehlerVon(GUELTIG.replace("appUrl: https://app.example/portal",
                "appUrl: https://app.example:8443/portal"));
        assertTrue(anderePort.contains("Allowlist"), anderePort);
    }

    @Test
    void allowlistPfadEintragErlaubtNurUnterpfade() {
        String meldung = fehlerVon(GUELTIG.replace("idpUrl: https://idp.example/realms/kunde",
                "idpUrl: https://idp.example/realms/kundenfremd"));

        assertTrue(meldung.contains("Allowlist"), meldung);
    }

    @Test
    void pfadTraversalUndZugangsdatenInUrlsWerdenAbgelehnt() {
        for (String boese : new String[] {
                "https://idp.example/realms/kunde/../master",
                "https://idp.example/realms/kunde/%2e%2e/master",
                "https://user:pw@idp.example/realms/kunde",
                "https://idp.example/realms/kunde?x=1"}) {
            String meldung = fehlerVon(GUELTIG.replace("idpUrl: https://idp.example/realms/kunde", "idpUrl: " + boese));
            assertTrue(meldung.contains("darf keine"), boese + " -> " + meldung);
            assertFalse(meldung.contains("pw@") && meldung.contains("geheim"), meldung);
        }
    }

    @Test
    void doppelteYamlSchluesselWerdenAbgelehnt() {
        assertTrue(fehlerVon(GUELTIG + "retentionTage: 5\nretentionTage: 6\n").contains("YAML nicht lesbar"));
    }

    @Test
    void fehlendeWerteWerdenAllesZusammenGemeldet() {
        String meldung = fehlerVon("retentionTage: 5\n");

        assertTrue(meldung.contains("'appUrl' fehlt"), meldung);
        assertTrue(meldung.contains("'idpUrl' fehlt"), meldung);
        assertTrue(meldung.contains("'allowlist' fehlt"), meldung);
        assertTrue(meldung.contains("'basicAuth' fehlt"), meldung);
    }

    @Test
    void ungesetztesSecretNenntDieReferenzNichtDenWert() {
        String meldung = fehlerVon(GUELTIG.replace("env:PW_ANTRAG", "env:NICHT_GESETZT"));

        assertTrue(meldung.contains("Secret 'env:NICHT_GESETZT' ist nicht gesetzt"), meldung);
    }

    @Test
    void ungueltigeReferenzUndUnbekannteSchluesselWerdenGemeldet() {
        String meldung = fehlerVon(GUELTIG.replace("env:PW_ANTRAG", "klartext")
                + "tippfehler: 1\n");

        assertTrue(meldung.contains("'env:' oder 'secret:'"), meldung);
        assertTrue(meldung.contains("Unbekannter Schlüssel 'tippfehler'"), meldung);
    }

    @Test
    void secretNameDarfNichtAusDemVerzeichnisAusbrechen() {
        String meldung = fehlerVon(GUELTIG.replace("env:PW_ANTRAG", "secret:../etc/passwd"));

        assertTrue(meldung.contains("ungültiger Secret-Name"), meldung);
    }

    @Test
    void ungueltigeZahlenUndDoppelteSindFehler() {
        String meldung = fehlerVon(GUELTIG + "retentionTage: 0\ndraftSichtbar: vielleicht\n"
                + "szenarioZeitlimitMinuten: zehn\n");

        assertTrue(meldung.contains("'retentionTage' muss eine ganze Zahl >= 1"), meldung);
        assertTrue(meldung.contains("'draftSichtbar' muss true oder false"), meldung);
        assertTrue(meldung.contains("'szenarioZeitlimitMinuten'"), meldung);
    }

    @Test
    void doppelterPersonaNameIstFehler() {
        String persona = """
                  - name: antragsteller
                    rolle: X
                    benutzername: y
                    passwortRef: env:PW_ANTRAG
                """;
        String meldung = fehlerVon(GUELTIG + persona);

        assertTrue(meldung.contains("Persona 'antragsteller' ist doppelt"), meldung);
    }

    @Test
    void kaputtesYamlUndFehlendeDateiBrechenMitKlarerMeldungAb() {
        assertTrue(fehlerVon("a: [unclosed").contains("YAML nicht lesbar"));
        assertTrue(fehlerVon("- liste").contains("YAML-Objekt"));
        KonfigurationException e = assertThrows(KonfigurationException.class,
                () -> KonfigurationLader.laden(tmp.resolve("gibt-es-nicht.yaml"), secrets()));
        assertTrue(e.getMessage().contains("nicht gefunden"));
    }

    @Test
    void passwoerterTauchenInToStringNichtAuf() {
        Konfiguration k = KonfigurationLader.parsen(GUELTIG, secrets());

        String text = k.toString();
        assertFalse(text.contains("geheim-persona"), text);
        assertFalse(text.contains("geheim-basic"), text);
    }

    @Test
    void artefakteSindAbschaltbarUndSupportEmailWirdGelesen() {
        Konfiguration k = KonfigurationLader.parsen(
                GUELTIG + "artefakteAufzeichnen: false\nsupportEmail: support@echoton.example\n", secrets());

        assertFalse(k.artefakteAufzeichnen());
        assertEquals("support@echoton.example", k.supportEmail());
    }

    @Test
    void ungueltigeSupportEmailWirdAbgelehnt() {
        assertTrue(fehlerVon(GUELTIG + "supportEmail: kein-mail\n").contains("'supportEmail'"));
        assertTrue(fehlerVon(GUELTIG + "supportEmail: a@b.example?cc=x@y.example\n").contains("'supportEmail'"));
    }

    @Test
    void stammdatenUndDatenbankZugangHabenDefaults() {
        Konfiguration k = KonfigurationLader.parsen(GUELTIG, secrets());

        assertEquals(java.util.List.of(), k.stammdaten());
        assertFalse(k.datenbankZugang());
    }

    @Test
    void stammdatenUndDatenbankZugangWerdenGelesen() {
        Konfiguration k = KonfigurationLader.parsen(
                GUELTIG + "stammdaten: [kundenstamm, ' mandant ']\ndatenbankZugang: true\n", secrets());

        assertEquals(java.util.List.of("kundenstamm", "mandant"), k.stammdaten());
        assertTrue(k.datenbankZugang());
    }

    @Test
    void ungueltigeStammdatenUndDatenbankZugangWerdenAbgelehnt() {
        assertTrue(fehlerVon(GUELTIG + "stammdaten: kundenstamm\n").contains("'stammdaten' muss eine Liste"));
        assertTrue(fehlerVon(GUELTIG + "stammdaten: [a, 1, '']\n").contains("'stammdaten[1]'"));
        assertTrue(fehlerVon(GUELTIG + "stammdaten: [a, '']\n").contains("'stammdaten[1]'"));
        assertTrue(fehlerVon(GUELTIG + "datenbankZugang: ja\n").contains("'datenbankZugang' muss true oder false"));
    }
}
