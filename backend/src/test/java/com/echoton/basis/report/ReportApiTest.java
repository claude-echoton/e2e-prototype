package com.echoton.basis.report;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.quarkus.test.junit.QuarkusTest;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.Test;

/** Der Kindprozess ist {@code fake-runner.mjs}. */
@QuarkusTest
class ReportApiTest {

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 1, 2, 3};

    private static io.restassured.specification.RequestSpecification auth() {
        return given().auth().preemptive().basic("tester", "geheim-basic");
    }

    private static String lauf(String szenarioId) {
        String id = auth().contentType(ContentType.JSON).body("{\"szenarioId\":\"" + szenarioId + "\"}")
                .post("/api/laeufe").then().statusCode(202).extract().path("id");
        Instant frist = Instant.now().plus(Duration.ofSeconds(30));
        while (Instant.now().isBefore(frist)) {
            String status = auth().get("/api/laeufe/" + id).path("lauf.status");
            if (status.equals("bestanden") || status.equals("fehlgeschlagen")) {
                return id;
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        }
        throw new AssertionError("Lauf " + id + " wurde nicht rechtzeitig fertig");
    }

    private static Map<String, String> zip(Response r) throws IOException {
        Map<String, String> inhalt = new LinkedHashMap<>();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(r.asByteArray()))) {
            ZipEntry e;
            while ((e = in.getNextEntry()) != null) {
                inhalt.put(e.getName(), new String(in.readAllBytes(), StandardCharsets.ISO_8859_1));
            }
        }
        return inhalt;
    }

    @Test
    void reportVerlangtZugang() {
        given().get("/api/laeufe/x/report").then().statusCode(401);
    }

    @Test
    void unbekannterLaufHatKeinenReport() {
        auth().get("/api/laeufe/gibt-es-nicht/report").then().statusCode(404);
    }

    @Test
    void bestandenerLaufHatKeinenReport() {
        auth().get("/api/laeufe/" + lauf("antrag-anlegen") + "/report").then().statusCode(409);
    }

    @Test
    void fehlgeschlagenerLaufLiefertMaskiertesReportZip() throws IOException {
        String id = lauf("antrag-genehmigen");
        Path ergebnis = Files.createDirectories(Path.of("target/test-daten/runs", id, "ergebnis/genehmigen"));
        Files.write(ergebnis.resolve("test-failed-1.png"), PNG);
        Files.writeString(ergebnis.resolve("storageState.json"), "{\"cookies\":[]}");

        Response r = auth().get("/api/laeufe/" + id + "/report");

        r.then().statusCode(200).contentType("application/zip")
                .header("Content-Disposition", containsString("report-antrag-genehmigen-" + id + ".zip"));
        Map<String, String> inhalt = zip(r);
        assertTrue(inhalt.get("bericht.json").contains("\"szenarioId\" : \"antrag-genehmigen\""));
        assertTrue(inhalt.get("bericht.json").contains("\"paketVersion\" : \"1.2.3\""));
        assertTrue(inhalt.get("bericht.json").contains("\"fehlerklasse\" : \"assertion\""));
        assertTrue(inhalt.get("schritte.txt").contains("Antrag prüfen") || inhalt.get("schritte.txt").contains("Antrag pr"));
        assertTrue(inhalt.get("logs.txt").contains("Login von a.muster mit *** fehlgeschlagen"), inhalt.get("logs.txt"));
        assertFalse(inhalt.get("logs.txt").contains("geheim-persona"));
        assertTrue(inhalt.get("umgebung.json").contains("https://app.test.example/portal"));
        assertFalse(inhalt.get("umgebung.json").contains("geheim"));
        assertTrue(inhalt.containsKey("screenshots/genehmigen_test-failed-1.png"), inhalt.keySet().toString());
        assertTrue(inhalt.keySet().stream().noneMatch(n -> n.toLowerCase().contains("storagestate")));
    }

    @Test
    void konfigurationSchaltetDieAufzeichnungSichtbarInDerUmgebungInfoEin() throws IOException {
        String id = lauf("antrag-genehmigen");

        Map<String, String> inhalt = zip(auth().get("/api/laeufe/" + id + "/report"));

        assertTrue(inhalt.get("umgebung.json").contains("\"artefakteAufzeichnen\" : true"));
        auth().get("/api/laeufe/" + id).then().body("lauf.status", equalTo("fehlgeschlagen"));
    }
}
