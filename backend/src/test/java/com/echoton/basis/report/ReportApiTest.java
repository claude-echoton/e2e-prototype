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

/** API seam test for the report: the child process is {@code fake-runner.mjs}. */
@QuarkusTest
class ReportApiTest {

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 1, 2, 3};

    private static io.restassured.specification.RequestSpecification auth() {
        return given().auth().preemptive().basic("tester", "s3cret-basic");
    }

    private static String run(String scenarioId) {
        String id = auth().contentType(ContentType.JSON).body("{\"scenarioId\":\"" + scenarioId + "\"}")
                .post("/api/runs").then().statusCode(202).extract().path("id");
        Instant deadline = Instant.now().plus(Duration.ofSeconds(30));
        while (Instant.now().isBefore(deadline)) {
            String status = auth().get("/api/runs/" + id).path("run.status");
            if (status.equals("passed") || status.equals("failed")) {
                return id;
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        }
        throw new AssertionError("Run " + id + " did not finish in time");
    }

    private static Map<String, String> zip(Response r) throws IOException {
        Map<String, String> content = new LinkedHashMap<>();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(r.asByteArray()))) {
            ZipEntry e;
            while ((e = in.getNextEntry()) != null) {
                content.put(e.getName(), new String(in.readAllBytes(), StandardCharsets.ISO_8859_1));
            }
        }
        return content;
    }

    @Test
    void reportRequiresAccess() {
        given().get("/api/runs/x/report").then().statusCode(401);
    }

    @Test
    void unknownRunHasNoReport() {
        auth().get("/api/runs/does-not-exist/report").then().statusCode(404);
    }

    @Test
    void passedRunHasNoReport() {
        auth().get("/api/runs/" + run("antrag-anlegen") + "/report").then().statusCode(409);
    }

    @Test
    void failedRunDeliversMaskedReportZip() throws IOException {
        String id = run("antrag-genehmigen");
        Path result = Files.createDirectories(Path.of("target/test-data/runs", id, "output/genehmigen"));
        Files.write(result.resolve("test-failed-1.png"), PNG);
        Files.writeString(result.resolve("storageState.json"), "{\"cookies\":[]}");

        Response r = auth().get("/api/runs/" + id + "/report");

        r.then().statusCode(200).contentType("application/zip")
                .header("Content-Disposition", containsString("report-antrag-genehmigen-" + id + ".zip"));
        Map<String, String> content = zip(r);
        assertTrue(content.get("report.json").contains("\"scenarioId\" : \"antrag-genehmigen\""));
        assertTrue(content.get("report.json").contains("\"packageVersion\" : \"1.2.3\""));
        assertTrue(content.get("report.json").contains("\"errorClass\" : \"assertion\""));
        assertTrue(content.get("steps.txt").contains("Antrag prüfen") || content.get("steps.txt").contains("Antrag pr"));
        assertTrue(content.get("logs.txt").contains("Login of a.muster with *** failed"), content.get("logs.txt"));
        assertFalse(content.get("logs.txt").contains("s3cret-persona"));
        assertTrue(content.get("environment.json").contains("https://app.test.example/portal"));
        assertFalse(content.get("environment.json").contains("s3cret"));
        assertTrue(content.containsKey("screenshots/genehmigen_test-failed-1.png"), content.keySet().toString());
        assertTrue(content.keySet().stream().noneMatch(n -> n.toLowerCase().contains("storagestate")));
    }

    @Test
    void configurationSwitchesRecordingVisibleInEnvironmentInfo() throws IOException {
        String id = run("antrag-genehmigen");

        Map<String, String> content = zip(auth().get("/api/runs/" + id + "/report"));

        assertTrue(content.get("environment.json").contains("\"recordArtifacts\" : true"));
        auth().get("/api/runs/" + id).then().body("run.status", equalTo("failed"));
    }
}
