package com.echoton.basis.testpackage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Module seam test at the package loader, see README "Test-Konventionen". */
class PackageLoaderTest {

    @TempDir
    Path testPackage;

    private final PackageLoader loader = new PackageLoader();

    private void manifest(String content) throws IOException {
        Files.writeString(testPackage.resolve("manifest.yaml"), content);
    }

    private void text(String path, String content) throws IOException {
        Path file = testPackage.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }

    private static final String HEADER = "package:\n  name: p\n  version: 1.0.0\nruntime: \">=0.1.0 <1.0.0\"\n";
    private static final String RUNTIME = "0.1.0";

    private String scenario(String lines) {
        return HEADER + "scenarios:\n  - id: s1\n" + lines;
    }

    private void errorWith(String expected) {
        InvalidPackageException errors = assertThrows(InvalidPackageException.class, () -> loader.load(testPackage, RUNTIME));
        assertTrue(errors.getMessage().contains(expected),
                "Message was: " + errors.getMessage());
    }

    @Test
    void loadsScenariosWithPathTagsAndText() throws IOException {
        manifest(scenario("""
                    title: Erster
                    path: [A, B, C]
                    tags: [smoke]
                    text: texts/s1.md
                    spec: specs/s1.spec.ts
                """));
        text("texts/s1.md", "Description");
        text("specs/s1.spec.ts", "// code");

        TestPackage loaded = loader.load(testPackage, RUNTIME);

        assertEquals("p", loaded.name());
        assertEquals("1.0.0", loaded.version());
        assertEquals(List.of(new Scenario("s1", "Erster", List.of("A", "B", "C"), List.of("smoke"),
                "Description", "specs/s1.spec.ts", null, true, Reversibility.NONE,
                Prerequisites.NONE, ReleaseStatus.RELEASED, null, false)), loaded.scenarios());
        assertEquals(">=0.1.0 <1.0.0", loaded.runtime());
    }

    @Test
    void specIstOptional() throws IOException {
        manifest(scenario("    title: T\n    path: [A]\n    text: t.md\n"));
        text("t.md", "x");
        assertEquals(null, loader.load(testPackage, RUNTIME).scenarios().get(0).spec());
    }

    @Test
    void missingSpecFileIsReported() throws IOException {
        manifest(scenario("    title: T\n    path: [A]\n    text: t.md\n    spec: missing.spec.ts\n"));
        text("t.md", "x");
        errorWith("Code-Datei 'missing.spec.ts' nicht gefunden");
    }

    @Test
    void specOutsidePackageIsRejected() throws IOException {
        manifest(scenario("    title: T\n    path: [A]\n    text: t.md\n    spec: ../x.spec.ts\n"));
        text("t.md", "x");
        errorWith("außerhalb des Pakets");
    }

    @Test
    void emptyScenarioListIsValid() throws IOException {
        manifest(HEADER + "scenarios: []\n");
        assertTrue(loader.load(testPackage, RUNTIME).scenarios().isEmpty());
    }

    @Test
    void missingManifestIsReported() {
        errorWith("manifest.yaml fehlt");
    }

    @Test
    void brokenYamlIsReported() throws IOException {
        manifest("package: [unklar\n");
        errorWith("Manifest ungültig");
    }

    @Test
    void missingPackageNameIsReported() throws IOException {
        manifest("package:\n  version: 1\nscenarios: []\n");
        errorWith("package.name");
    }

    @Test
    void missingScenarioListIsReported() throws IOException {
        manifest(HEADER);
        errorWith("'scenarios' muss eine Liste sein");
    }

    @Test
    void missingTitleIsReportedWithScenarioId() throws IOException {
        manifest(scenario("    path: [A]\n    text: t.md\n"));
        errorWith("Szenario 's1': title");
    }

    @Test
    void emptyTitleAsNullIsReported() throws IOException {
        manifest(scenario("    title: null\n    path: [A]\n    text: t.md\n"));
        errorWith("Szenario 's1': title");
    }

    @Test
    void missingPathIsReported() throws IOException {
        manifest(scenario("    title: T\n    text: t.md\n"));
        errorWith("Szenario 's1': path");
    }

    @Test
    void emptyPathIsReported() throws IOException {
        manifest(scenario("    title: T\n    path: []\n    text: t.md\n"));
        errorWith("darf nicht leer sein");
    }

    @Test
    void missingTextFileIsReported() throws IOException {
        manifest(scenario("    title: T\n    path: [A]\n    text: missing.md\n"));
        errorWith("Textdatei 'missing.md' nicht gefunden");
    }

    @Test
    void textFileOutsidePackageIsRejected() throws IOException {
        manifest(scenario("    title: T\n    path: [A]\n    text: ../s3cret.md\n"));
        errorWith("außerhalb des Pakets");
    }

    @Test
    void timeLimitMinutesIsReadFromManifest() throws IOException {
        manifest(scenario("    title: T\n    path: [A]\n    text: t.md\n    timeLimitMinutes: 25\n"));
        text("t.md", "x");
        assertEquals(25, loader.load(testPackage, RUNTIME).scenarios().get(0).timeLimitMinutes());
    }

    @Test
    void timeLimitMinutesIsOptional() throws IOException {
        manifest(scenario("    title: T\n    path: [A]\n    text: t.md\n"));
        text("t.md", "x");
        assertEquals(null, loader.load(testPackage, RUNTIME).scenarios().get(0).timeLimitMinutes());
    }

    @Test
    void invalidTimeLimitIsReported() throws IOException {
        text("t.md", "x");
        for (String value : new String[] {"0", "-3", "ten", "1.5"}) {
            manifest(scenario("    title: T\n    path: [A]\n    text: t.md\n    timeLimitMinutes: " + value + "\n"));
            errorWith("Szenario 's1': timeLimitMinutes");
        }
    }

    @Test
    void dataModeIsOfferedByDefault() throws IOException {
        manifest(scenario("    title: T\n    path: [A]\n    text: t.md\n"));
        text("t.md", "x");
        assertEquals(true, loader.load(testPackage, RUNTIME).scenarios().get(0).dataMode());
    }

    @Test
    void dataModeFalseDisablesDataMode() throws IOException {
        manifest(scenario("    title: T\n    path: [A]\n    text: t.md\n    dataMode: false\n"));
        text("t.md", "x");
        assertEquals(false, loader.load(testPackage, RUNTIME).scenarios().get(0).dataMode());
    }

    @Test
    void invalidDataModeIsReported() throws IOException {
        text("t.md", "x");
        for (String value : new String[] {"nope", "0", "[]"}) {
            manifest(scenario("    title: T\n    path: [A]\n    text: t.md\n    dataMode: " + value + "\n"));
            errorWith("Szenario 's1': dataMode");
        }
    }

    @Test
    void duplicateIdIsReported() throws IOException {
        manifest(HEADER + """
                scenarios:
                  - {id: s1, title: T, path: [A], text: t.md}
                  - {id: s1, title: U, path: [A], text: t.md}
                """);
        text("t.md", "x");
        errorWith("doppelt");
    }

    private void appendToScenario(String lines) throws IOException {
        manifest(scenario("    title: T\n    path: [A]\n    text: t.md\n" + lines));
        text("t.md", "The text\n");
    }

    @Test
    void releaseStatusDefaultsToReleased() throws IOException {
        appendToScenario("");
        assertEquals(ReleaseStatus.RELEASED, loader.load(testPackage, RUNTIME).scenarios().get(0).status());
    }

    @Test
    void draftIsRead() throws IOException {
        appendToScenario("    status: draft\n");
        assertEquals(ReleaseStatus.DRAFT, loader.load(testPackage, RUNTIME).scenarios().get(0).status());
    }

    @Test
    void unknownStatusIsRejected() throws IOException {
        appendToScenario("    status: done\n");
        errorWith("status muss 'released' oder 'draft' sein");
    }

    @Test
    void nonTextualStatusIsRejected() throws IOException {
        appendToScenario("    status: [draft]\n");
        errorWith("status muss 'released' oder 'draft' sein");
    }

    @Test
    void runtimeIsMissingInManifest() throws IOException {
        manifest("package:\n  name: p\n  version: 1.0.0\nscenarios: []\n");
        errorWith("Pflichtfeld 'runtime' fehlt");
    }

    @Test
    void incompatiblePackageIsRejected() throws IOException {
        manifest("package:\n  name: p\n  version: 1.0.0\nruntime: \">=2.0.0 <3.0.0\"\nscenarios: []\n");
        errorWith("verlangt Runtime '>=2.0.0 <3.0.0', die Basis liefert 0.1.0");
    }

    @Test
    void upperBoundOfRangeIsExcluded() throws IOException {
        manifest("package:\n  name: p\n  version: 1.0.0\nruntime: \">=0.1.0 <1.0.0\"\nscenarios: []\n");
        assertThrows(InvalidPackageException.class, () -> loader.load(testPackage, "1.0.0"));
        assertEquals("p", loader.load(testPackage, "0.9.9").name());
    }

    @Test
    void unreadableRangeIsReported() throws IOException {
        manifest("package:\n  name: p\n  version: 1.0.0\nruntime: \"newer\"\nscenarios: []\n");
        errorWith("'runtime' ist keine lesbare Versionsspanne");
    }

    @Test
    void textHashMatchesText() throws IOException {
        appendToScenario("    textHash: " + TextVersion.shortHash("The text\n") + "\n");
        Scenario s = loader.load(testPackage, RUNTIME).scenarios().get(0);
        assertEquals(false, s.outdated());
        assertEquals(TextVersion.shortHash("The text\n"), s.textHash());
    }

    @Test
    void fullHashAndUppercaseAreValid() throws IOException {
        appendToScenario("    textHash: " + TextVersion.hash("The text\n").toUpperCase() + "\n");
        assertEquals(false, loader.load(testPackage, RUNTIME).scenarios().get(0).outdated());
    }

    @Test
    void changedTextMakesCodeOutdated() throws IOException {
        appendToScenario("    textHash: " + TextVersion.shortHash("The text\n") + "\n");
        text("t.md", "The changed text\n");
        assertEquals(true, loader.load(testPackage, RUNTIME).scenarios().get(0).outdated());
    }

    @Test
    void withoutTextHashNothingIsOutdated() throws IOException {
        appendToScenario("");
        Scenario s = loader.load(testPackage, RUNTIME).scenarios().get(0);
        assertEquals(false, s.outdated());
        assertEquals(null, s.textHash());
    }

    @Test
    void invalidTextHashIsRejected() throws IOException {
        appendToScenario("    textHash: too-short\n");
        errorWith("textHash muss ein Hex-Hash des Szenariotexts sein");
    }

    @Test
    void nonTextualTextHashIsRejected() throws IOException {
        appendToScenario("    textHash: 123456789012\n");
        // YAML reads the number as a number, not as text
        errorWith("textHash muss ein Hex-Hash des Szenariotexts sein");
    }

    @Test
    void reversibilityIsReadAndDefaultsToNone() throws IOException {
        text("t.md", "x");
        manifest(scenario("    title: T\n    path: [A]\n    text: t.md\n"));
        assertEquals(Reversibility.NONE, loader.load(testPackage, RUNTIME).scenarios().get(0).reversibility());
        for (Reversibility r : Reversibility.values()) {
            manifest(scenario("    title: T\n    path: [A]\n    text: t.md\n    reversibility: " + r.value() + "\n"));
            assertEquals(r, loader.load(testPackage, RUNTIME).scenarios().get(0).reversibility());
        }
    }

    @Test
    void invalidReversibilityIsReported() throws IOException {
        text("t.md", "x");
        for (String value : new String[] {"maybe", "[a]", "1"}) {
            manifest(scenario("    title: T\n    path: [A]\n    text: t.md\n    reversibility: " + value + "\n"));
            errorWith("Szenario 's1': reversibility");
        }
    }

    @Test
    void prerequisitesAreRead() throws IOException {
        text("t.md", "x");
        manifest(scenario("""
                    title: T
                    path: [A]
                    text: t.md
                    prerequisites:
                      personas: [antragsteller]
                      masterData: [kundenstamm, mandant]
                      database: true
                """));
        assertEquals(new Prerequisites(List.of("antragsteller"), List.of("kundenstamm", "mandant"), true),
                loader.load(testPackage, RUNTIME).scenarios().get(0).prerequisites());
    }

    @Test
    void partialPrerequisitesAreCompletedWithDefaults() throws IOException {
        text("t.md", "x");
        manifest(scenario("    title: T\n    path: [A]\n    text: t.md\n    prerequisites:\n      masterData: [x]\n"));
        assertEquals(new Prerequisites(List.of(), List.of("x"), false),
                loader.load(testPackage, RUNTIME).scenarios().get(0).prerequisites());
    }

    @Test
    void invalidPrerequisitesAreReported() throws IOException {
        text("t.md", "x");
        String header = "    title: T\n    path: [A]\n    text: t.md\n    prerequisites:";
        manifest(scenario(header + " [a]\n"));
        errorWith("prerequisites muss eine Map sein");
        manifest(scenario(header + "\n      database: maybe\n"));
        errorWith("prerequisites.database muss true oder false sein");
        manifest(scenario(header + "\n      personas: a\n"));
        errorWith("prerequisites.personas' muss eine Liste sein");
        manifest(scenario(header + "\n      masterData: ['']\n"));
        errorWith("prerequisites.masterData' enthält einen leeren Eintrag");
    }
}
