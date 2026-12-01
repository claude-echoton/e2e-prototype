package com.echoton.basis.report;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.echoton.basis.run.ErrorClass;
import com.echoton.basis.run.Run;
import com.echoton.basis.run.RunEvent;
import com.echoton.basis.run.RunStatus;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ReportBuilderTest {

    private static final String PASSWORD = "s3cret-persona";
    private static final String BASIC = "s3cret-basic";
    private static final String BASIC_BASE64 = Base64.getEncoder()
            .encodeToString(("tester:" + BASIC).getBytes(StandardCharsets.UTF_8));
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0, 1, 2, (byte) 0xff};

    @TempDir
    Path runPath;

    private final ObjectMapper json = new ObjectMapper();

    private Run run() {
        return new Run("run-1", "antrag-anlegen", "abc", "1.2.3", "Maria", false, RunStatus.FAILED,
                ErrorClass.ASSERTION, "Status differs, password " + PASSWORD, Instant.parse("2026-12-01T10:00:00Z"),
                Instant.parse("2026-12-01T10:00:01Z"), Instant.parse("2026-12-01T10:00:05Z"));
    }

    private List<RunEvent> events() {
        return List.of(
                new RunEvent(1, Instant.parse("2026-12-01T10:00:02Z"), "step",
                        "{\"basis\":1,\"type\":\"step\",\"name\":\"Antrag anlegen\",\"status\":\"started\"}"),
                new RunEvent(2, Instant.parse("2026-12-01T10:00:03Z"), "step",
                        "{\"basis\":1,\"type\":\"step\",\"name\":\"Antrag anlegen\",\"status\":\"error\",\"durationMs\":42}"),
                new RunEvent(3, Instant.parse("2026-12-01T10:00:03Z"), "log",
                        "{\"basis\":1,\"type\":\"log\",\"source\":\"stderr\",\"text\":\"Login with " + PASSWORD
                                + " and Authorization: Basic " + BASIC_BASE64 + "\"}"));
    }

    private Map<String, byte[]> build() throws IOException {
        Map<String, Object> environment = new LinkedHashMap<>();
        environment.put("appUrl", "https://app.example");
        environment.put("java", "21");
        ByteArrayOutputStream bytesOut = new ByteArrayOutputStream();
        new ReportBuilder().build(new ReportBuilder.Input(run(), "Antrag anlegen", "abc123", events(), runPath,
                environment, ReportBuilder.secretsWithBasicAuth("tester", BASIC, List.of(PASSWORD))), bytesOut);
        return read(bytesOut.toByteArray());
    }

    private static Map<String, byte[]> read(byte[] zip) throws IOException {
        Map<String, byte[]> content = new LinkedHashMap<>();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            ZipEntry e;
            while ((e = in.getNextEntry()) != null) {
                content.put(e.getName(), in.readAllBytes());
            }
        }
        return content;
    }

    private static String text(Map<String, byte[]> zip, String name) {
        return new String(zip.get(name), StandardCharsets.UTF_8);
    }

    private byte[] traceArchive() throws IOException {
        ByteArrayOutputStream bytesOut = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(bytesOut)) {
            z.putNextEntry(new ZipEntry("0-trace.trace"));
            z.write(("{\"type\":\"fill\",\"params\":{\"value\":\"" + PASSWORD + "\"}}\n").getBytes(StandardCharsets.UTF_8));
            z.closeEntry();
            z.putNextEntry(new ZipEntry("0-trace.network"));
            z.write(("{\"headers\":[{\"name\":\"Authorization\",\"value\":\"Basic " + BASIC_BASE64 + "\"}]}\n")
                    .getBytes(StandardCharsets.UTF_8));
            z.closeEntry();
            z.putNextEntry(new ZipEntry("resources/bild.png"));
            z.write(PNG);
            z.closeEntry();
        }
        return bytesOut.toByteArray();
    }

    private void createArtifacts() throws IOException {
        Path result = Files.createDirectories(runPath.resolve("output/antrag-anlegen-chromium"));
        Files.write(result.resolve("test-failed-1.png"), PNG);
        Files.write(result.resolve("trace.zip"), traceArchive());
        Files.writeString(runPath.resolve("output/storageState.json"), "{\"cookies\":[{\"name\":\"sid\"}]}");
        Files.writeString(result.resolve("antragsteller-storageState.json"), "{\"cookies\":[]}");
    }

    @Test
    void zipContainsSummaryStepsLogsAndEnvironment() throws IOException {
        Map<String, byte[]> zip = build();

        JsonNode report = json.readTree(zip.get("report.json"));
        assertEquals("antrag-anlegen", report.path("scenarioId").asText());
        assertEquals("abc123", report.path("scenarioVersion").asText());
        assertEquals("1.2.3", report.path("packageVersion").asText());
        assertEquals("assertion", report.path("errorClass").asText());
        assertTrue(report.path("errorMessage").asText().startsWith("Status differs"));
        assertTrue(text(zip, "steps.txt").contains("error Antrag anlegen (42 ms)"));
        assertTrue(text(zip, "logs.txt").contains("[stderr] Login with"));
        assertEquals("https://app.example", json.readTree(zip.get("environment.json")).path("appUrl").asText());
    }

    @Test
    void passwordsAndBasicAuthAreMaskedInTexts() throws IOException {
        Map<String, byte[]> zip = build();

        for (String name : List.of("report.json", "logs.txt")) {
            String t = text(zip, name);
            assertFalse(t.contains(PASSWORD), name);
            assertFalse(t.contains(BASIC_BASE64), name);
        }
        assertTrue(text(zip, "logs.txt").contains("Login with *** and Authorization: Basic ***"));
    }

    @Test
    void traceTextsAreMaskedImagesUnchanged() throws IOException {
        createArtifacts();

        Map<String, byte[]> zip = build();

        Map<String, byte[]> trace = read(zip.get("trace/antrag-anlegen-chromium_trace.zip"));
        assertFalse(text(trace, "0-trace.trace").contains(PASSWORD));
        assertTrue(text(trace, "0-trace.trace").contains("\"value\":\"***\""));
        assertFalse(text(trace, "0-trace.network").contains(BASIC_BASE64));
        assertArrayEquals(PNG, trace.get("resources/bild.png"));
    }

    @Test
    void screenshotsAreIncludedStorageStateNever() throws IOException {
        createArtifacts();

        Map<String, byte[]> zip = build();

        assertArrayEquals(PNG, zip.get("screenshots/antrag-anlegen-chromium_test-failed-1.png"));
        assertTrue(zip.keySet().stream().noneMatch(n -> n.toLowerCase().contains("storagestate")), zip.keySet().toString());
    }

    @Test
    void withoutArtifactsNoScreenshotsAndNoTrace() throws IOException {
        Map<String, byte[]> zip = build();

        assertTrue(zip.keySet().stream().noneMatch(n -> n.startsWith("screenshots/") || n.startsWith("trace/")));
    }

    @Test
    void maskingCoversJsonAndUrlNotations() {
        Masking m = new Masking(List.of("pa\"ss wort"));

        assertEquals("a=*** b=*** c=*** d=*** e=***",
                m.mask("a=pa\"ss wort b=pa\\\"ss wort c=pa%22ss+wort d=pa%22ss%20wort e=pa%22ss%20wort"));
    }
}
