package com.echoton.basis.report;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.echoton.basis.lauf.Fehlerklasse;
import com.echoton.basis.lauf.Lauf;
import com.echoton.basis.lauf.LaufEreignis;
import com.echoton.basis.lauf.LaufStatus;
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

    private static final String PASSWORT = "geheim-persona";
    private static final String BASIC = "geheim-basic";
    private static final String BASIC_BASE64 = Base64.getEncoder()
            .encodeToString(("tester:" + BASIC).getBytes(StandardCharsets.UTF_8));
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0, 1, 2, (byte) 0xff};

    @TempDir
    Path laufPfad;

    private final ObjectMapper json = new ObjectMapper();

    private Lauf lauf() {
        return new Lauf("lauf-1", "antrag-anlegen", "abc", "1.2.3", "Maria", false, LaufStatus.FEHLGESCHLAGEN,
                Fehlerklasse.ASSERTION, "Status weicht ab, Passwort " + PASSWORT, Instant.parse("2026-12-01T10:00:00Z"),
                Instant.parse("2026-12-01T10:00:01Z"), Instant.parse("2026-12-01T10:00:05Z"));
    }

    private List<LaufEreignis> ereignisse() {
        return List.of(
                new LaufEreignis(1, Instant.parse("2026-12-01T10:00:02Z"), "schritt",
                        "{\"basis\":1,\"typ\":\"schritt\",\"name\":\"Antrag anlegen\",\"status\":\"gestartet\"}"),
                new LaufEreignis(2, Instant.parse("2026-12-01T10:00:03Z"), "schritt",
                        "{\"basis\":1,\"typ\":\"schritt\",\"name\":\"Antrag anlegen\",\"status\":\"fehler\",\"dauerMs\":42}"),
                new LaufEreignis(3, Instant.parse("2026-12-01T10:00:03Z"), "log",
                        "{\"basis\":1,\"typ\":\"log\",\"quelle\":\"stderr\",\"text\":\"Login mit " + PASSWORT
                                + " und Authorization: Basic " + BASIC_BASE64 + "\"}"));
    }

    private Map<String, byte[]> bauen() throws IOException {
        Map<String, Object> umgebung = new LinkedHashMap<>();
        umgebung.put("appUrl", "https://app.example");
        umgebung.put("java", "21");
        ByteArrayOutputStream aus = new ByteArrayOutputStream();
        new ReportBuilder().bauen(new ReportBuilder.Eingabe(lauf(), "Antrag anlegen", "abc123", ereignisse(), laufPfad,
                umgebung, ReportBuilder.secretsMitBasicAuth("tester", BASIC, List.of(PASSWORT))), aus);
        return lesen(aus.toByteArray());
    }

    private static Map<String, byte[]> lesen(byte[] zip) throws IOException {
        Map<String, byte[]> inhalt = new LinkedHashMap<>();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            ZipEntry e;
            while ((e = in.getNextEntry()) != null) {
                inhalt.put(e.getName(), in.readAllBytes());
            }
        }
        return inhalt;
    }

    private static String text(Map<String, byte[]> zip, String name) {
        return new String(zip.get(name), StandardCharsets.UTF_8);
    }

    private byte[] traceArchiv() throws IOException {
        ByteArrayOutputStream aus = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(aus)) {
            z.putNextEntry(new ZipEntry("0-trace.trace"));
            z.write(("{\"type\":\"fill\",\"params\":{\"value\":\"" + PASSWORT + "\"}}\n").getBytes(StandardCharsets.UTF_8));
            z.closeEntry();
            z.putNextEntry(new ZipEntry("0-trace.network"));
            z.write(("{\"headers\":[{\"name\":\"Authorization\",\"value\":\"Basic " + BASIC_BASE64 + "\"}]}\n")
                    .getBytes(StandardCharsets.UTF_8));
            z.closeEntry();
            z.putNextEntry(new ZipEntry("resources/bild.png"));
            z.write(PNG);
            z.closeEntry();
        }
        return aus.toByteArray();
    }

    private void artefakteAnlegen() throws IOException {
        Path ergebnis = Files.createDirectories(laufPfad.resolve("ergebnis/antrag-anlegen-chromium"));
        Files.write(ergebnis.resolve("test-failed-1.png"), PNG);
        Files.write(ergebnis.resolve("trace.zip"), traceArchiv());
        Files.writeString(laufPfad.resolve("ergebnis/storageState.json"), "{\"cookies\":[{\"name\":\"sid\"}]}");
        Files.writeString(ergebnis.resolve("antragsteller-storageState.json"), "{\"cookies\":[]}");
    }

    @Test
    void zipEnthaeltEckdatenSchritteLogsUndUmgebung() throws IOException {
        Map<String, byte[]> zip = bauen();

        JsonNode bericht = json.readTree(zip.get("bericht.json"));
        assertEquals("antrag-anlegen", bericht.path("szenarioId").asText());
        assertEquals("abc123", bericht.path("szenarioVersion").asText());
        assertEquals("1.2.3", bericht.path("paketVersion").asText());
        assertEquals("assertion", bericht.path("fehlerklasse").asText());
        assertTrue(bericht.path("fehlermeldung").asText().startsWith("Status weicht ab"));
        assertTrue(text(zip, "schritte.txt").contains("fehler Antrag anlegen (42 ms)"));
        assertTrue(text(zip, "logs.txt").contains("[stderr] Login mit"));
        assertEquals("https://app.example", json.readTree(zip.get("umgebung.json")).path("appUrl").asText());
    }

    @Test
    void passwoerterUndBasicAuthSindInTextenMaskiert() throws IOException {
        Map<String, byte[]> zip = bauen();

        for (String name : List.of("bericht.json", "logs.txt")) {
            String t = text(zip, name);
            assertFalse(t.contains(PASSWORT), name);
            assertFalse(t.contains(BASIC_BASE64), name);
        }
        assertTrue(text(zip, "logs.txt").contains("Login mit *** und Authorization: Basic ***"));
    }

    @Test
    void traceTexteSindMaskiertBilderUnveraendert() throws IOException {
        artefakteAnlegen();

        Map<String, byte[]> zip = bauen();

        Map<String, byte[]> trace = lesen(zip.get("trace/antrag-anlegen-chromium_trace.zip"));
        assertFalse(text(trace, "0-trace.trace").contains(PASSWORT));
        assertTrue(text(trace, "0-trace.trace").contains("\"value\":\"***\""));
        assertFalse(text(trace, "0-trace.network").contains(BASIC_BASE64));
        assertArrayEquals(PNG, trace.get("resources/bild.png"));
    }

    @Test
    void screenshotsSindEnthaltenStorageStateNie() throws IOException {
        artefakteAnlegen();

        Map<String, byte[]> zip = bauen();

        assertArrayEquals(PNG, zip.get("screenshots/antrag-anlegen-chromium_test-failed-1.png"));
        assertTrue(zip.keySet().stream().noneMatch(n -> n.toLowerCase().contains("storagestate")), zip.keySet().toString());
    }

    @Test
    void ohneArtefakteEntstehenKeineScreenshotsUndKeinTrace() throws IOException {
        Map<String, byte[]> zip = bauen();

        assertTrue(zip.keySet().stream().noneMatch(n -> n.startsWith("screenshots/") || n.startsWith("trace/")));
    }

    @Test
    void maskierungErfasstJsonUndUrlSchreibweisen() {
        Maskierung m = new Maskierung(List.of("pa\"ss wort"));

        assertEquals("a=*** b=*** c=*** d=*** e=***",
                m.maskiere("a=pa\"ss wort b=pa\\\"ss wort c=pa%22ss+wort d=pa%22ss%20wort e=pa%22ss%20wort"));
    }
}
