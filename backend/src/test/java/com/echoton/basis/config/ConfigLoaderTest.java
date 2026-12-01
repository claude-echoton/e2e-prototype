package com.echoton.basis.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Module seam test, see README "Test-Konventionen". */
class ConfigLoaderTest {

    private static final Map<String, String> ENV = Map.of(
            "BASIS_USER", "tester",
            "BASIS_PASS", "s3cret-basic",
            "PW_ANTRAG", "s3cret-persona");

    private static final String VALID = """
            appUrl: https://app.example/portal
            idpUrl: https://idp.example/realms/kunde
            allowlist:
              - https://app.example
              - https://idp.example/realms/kunde
            basicAuth:
              userRef: env:BASIS_USER
              passwordRef: env:BASIS_PASS
            personas:
              - name: antragsteller
                role: Antragsteller
                username: a.muster
                passwordRef: env:PW_ANTRAG
            """;

    @TempDir
    Path tmp;

    private SecretSource secrets() {
        return new SecretSource(ENV, tmp);
    }

    private String errorOf(String yaml) {
        return assertThrows(ConfigException.class, () -> ConfigLoader.parse(yaml, secrets()))
                .getMessage();
    }

    @Test
    void validConfigurationIsLoadedWithDefaults() {
        Config k = ConfigLoader.parse(VALID, secrets());

        assertEquals("https://app.example/portal", k.appUrl().toString());
        assertEquals(30, k.retentionDays());
        assertEquals(10, k.scenarioTimeLimitMinutes());
        assertFalse(k.draftVisible());
        assertTrue(k.recordArtifacts());
        assertEquals(null, k.supportEmail());
        assertEquals("s3cret-persona", k.personas().get(0).password());
        assertEquals("s3cret-basic", k.basicAuth().password());
    }

    @Test
    void yamlValuesOverrideDefaults() {
        Config k = ConfigLoader.parse(
                VALID + "retentionDays: 7\nscenarioTimeLimitMinutes: 25\ndraftVisible: true\n", secrets());

        assertEquals(7, k.retentionDays());
        assertEquals(25, k.scenarioTimeLimitMinutes());
        assertTrue(k.draftVisible());
    }

    @Test
    void dockerSecretFileIsReadAsSecret() throws Exception {
        Files.writeString(tmp.resolve("persona-pw"), "from-file\n");
        String yaml = VALID.replace("env:PW_ANTRAG", "secret:persona-pw");

        Config k = ConfigLoader.parse(yaml, secrets());

        assertEquals("from-file", k.personas().get(0).password());
    }

    @Test
    void appUrlOutsideAllowlistRefusesStartup() {
        String message = errorOf(VALID.replace("appUrl: https://app.example/portal",
                "appUrl: https://foreign.example/portal"));

        assertTrue(message.contains("appUrl https://foreign.example/portal steht nicht in der Allowlist"), message);
    }

    @Test
    void idpUrlOutsideAllowlistRefusesStartup() {
        String message = errorOf(VALID.replace("idpUrl: https://idp.example/realms/kunde",
                "idpUrl: https://idp.example/realms/other"));

        assertTrue(message.contains("idpUrl"), message);
        assertTrue(message.contains("Allowlist"), message);
    }

    @Test
    void allowlistComparesSchemeHostAndPortNotJustPrefix() {
        String message = errorOf(VALID.replace("appUrl: https://app.example/portal",
                "appUrl: https://app.example.evil.test/portal"));
        assertTrue(message.contains("Allowlist"), message);

        String otherScheme = errorOf(VALID.replace("appUrl: https://app.example/portal",
                "appUrl: http://app.example/portal"));
        assertTrue(otherScheme.contains("Allowlist"), otherScheme);

        String otherPort = errorOf(VALID.replace("appUrl: https://app.example/portal",
                "appUrl: https://app.example:8443/portal"));
        assertTrue(otherPort.contains("Allowlist"), otherPort);
    }

    @Test
    void allowlistPathEntryAllowsOnlySubpaths() {
        String message = errorOf(VALID.replace("idpUrl: https://idp.example/realms/kunde",
                "idpUrl: https://idp.example/realms/other-customer"));

        assertTrue(message.contains("Allowlist"), message);
    }

    @Test
    void pathTraversalAndCredentialsInUrlsAreRejected() {
        for (String evil : new String[] {
                "https://idp.example/realms/kunde/../master",
                "https://idp.example/realms/kunde/%2e%2e/master",
                "https://user:pw@idp.example/realms/kunde",
                "https://idp.example/realms/kunde?x=1"}) {
            String message = errorOf(VALID.replace("idpUrl: https://idp.example/realms/kunde", "idpUrl: " + evil));
            assertTrue(message.contains("darf keine"), evil + " -> " + message);
            assertFalse(message.contains("pw@") && message.contains("s3cret"), message);
        }
    }

    @Test
    void duplicateYamlKeysAreRejected() {
        assertTrue(errorOf(VALID + "retentionDays: 5\nretentionDays: 6\n").contains("YAML nicht lesbar"));
    }

    @Test
    void missingValuesAreReportedTogether() {
        String message = errorOf("retentionDays: 5\n");

        assertTrue(message.contains("'appUrl' fehlt"), message);
        assertTrue(message.contains("'idpUrl' fehlt"), message);
        assertTrue(message.contains("'allowlist' fehlt"), message);
        assertTrue(message.contains("'basicAuth' fehlt"), message);
    }

    @Test
    void unsetSecretNamesReferenceNotValue() {
        String message = errorOf(VALID.replace("env:PW_ANTRAG", "env:NOT_SET"));

        assertTrue(message.contains("Secret 'env:NOT_SET' ist nicht gesetzt"), message);
    }

    @Test
    void invalidReferenceAndUnknownKeysAreReported() {
        String message = errorOf(VALID.replace("env:PW_ANTRAG", "klartext")
                + "tippfehler: 1\n");

        assertTrue(message.contains("'env:' oder 'secret:'"), message);
        assertTrue(message.contains("Unbekannter Schlüssel 'tippfehler'"), message);
    }

    @Test
    void secretNameMustNotEscapeDirectory() {
        String message = errorOf(VALID.replace("env:PW_ANTRAG", "secret:../etc/passwd"));

        assertTrue(message.contains("ungültiger Secret-Name"), message);
    }

    @Test
    void invalidNumbersAndDuplicatesAreErrors() {
        String message = errorOf(VALID + "retentionDays: 0\ndraftVisible: vielleicht\n"
                + "scenarioTimeLimitMinutes: zehn\n");

        assertTrue(message.contains("'retentionDays' muss eine ganze Zahl >= 1"), message);
        assertTrue(message.contains("'draftVisible' muss true oder false"), message);
        assertTrue(message.contains("'scenarioTimeLimitMinutes'"), message);
    }

    @Test
    void duplicatePersonaNameIsError() {
        String persona = """
                  - name: antragsteller
                    role: X
                    username: y
                    passwordRef: env:PW_ANTRAG
                """;
        String message = errorOf(VALID + persona);

        assertTrue(message.contains("Persona 'antragsteller' ist doppelt"), message);
    }

    @Test
    void brokenYamlAndMissingFileAbortWithClearMessage() {
        assertTrue(errorOf("a: [unclosed").contains("YAML nicht lesbar"));
        assertTrue(errorOf("- liste").contains("YAML-Objekt"));
        ConfigException e = assertThrows(ConfigException.class,
                () -> ConfigLoader.load(tmp.resolve("does-not-exist.yaml"), secrets()));
        assertTrue(e.getMessage().contains("nicht gefunden"));
    }

    @Test
    void passwordsDoNotAppearInToString() {
        Config k = ConfigLoader.parse(VALID, secrets());

        String text = k.toString();
        assertFalse(text.contains("s3cret-persona"), text);
        assertFalse(text.contains("s3cret-basic"), text);
    }

    @Test
    void artifactsCanBeDisabledAndSupportEmailIsRead() {
        Config k = ConfigLoader.parse(
                VALID + "recordArtifacts: false\nsupportEmail: support@echoton.example\n", secrets());

        assertFalse(k.recordArtifacts());
        assertEquals("support@echoton.example", k.supportEmail());
    }

    @Test
    void invalidSupportEmailIsRejected() {
        assertTrue(errorOf(VALID + "supportEmail: not-an-email\n").contains("'supportEmail'"));
        assertTrue(errorOf(VALID + "supportEmail: a@b.example?cc=x@y.example\n").contains("'supportEmail'"));
    }

    @Test
    void masterDataAndDatabaseAccessHaveDefaults() {
        Config k = ConfigLoader.parse(VALID, secrets());

        assertEquals(java.util.List.of(), k.masterData());
        assertFalse(k.databaseAccess());
    }

    @Test
    void masterDataAndDatabaseAccessAreRead() {
        Config k = ConfigLoader.parse(
                VALID + "masterData: [kundenstamm, ' mandant ']\ndatabaseAccess: true\n", secrets());

        assertEquals(java.util.List.of("kundenstamm", "mandant"), k.masterData());
        assertTrue(k.databaseAccess());
    }

    @Test
    void invalidMasterDataAndDatabaseAccessAreRejected() {
        assertTrue(errorOf(VALID + "masterData: kundenstamm\n").contains("'masterData' muss eine Liste"));
        assertTrue(errorOf(VALID + "masterData: [a, 1, '']\n").contains("'masterData[1]'"));
        assertTrue(errorOf(VALID + "masterData: [a, '']\n").contains("'masterData[1]'"));
        assertTrue(errorOf(VALID + "databaseAccess: maybe\n").contains("'databaseAccess' muss true oder false"));
    }
}
