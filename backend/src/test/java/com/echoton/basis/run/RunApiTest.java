package com.echoton.basis.run;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.time.Instant;
import org.eclipse.microprofile.config.ConfigProvider;
import org.junit.jupiter.api.Test;

/** API seam test for runs: the child process is {@code fake-runner.mjs}, which plays back the scenario's "spec". */
@QuarkusTest
class RunApiTest {

    private static io.restassured.specification.RequestSpecification auth() {
        return given().auth().preemptive().basic("tester", "s3cret-basic");
    }

    private static String start(String scenarioId) {
        return auth().contentType(ContentType.JSON).body("{\"scenarioId\":\"" + scenarioId + "\",\"name\":\"Maria\"}")
                .post("/api/runs").then().statusCode(202).extract().path("id");
    }

    private static Response awaitFinished(String id) {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(30));
        while (Instant.now().isBefore(deadline)) {
            Response r = auth().get("/api/runs/" + id);
            String status = r.path("run.status");
            if (status.equals("passed") || status.equals("failed")) {
                return r;
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        }
        throw new AssertionError("Run " + id + " did not finish in time");
    }

    private static String events(String id) {
        return auth().accept("text/event-stream").get("/api/runs/" + id + "/events").then().statusCode(200)
                .extract().asString();
    }

    @Test
    void runsRequireAccess() {
        given().contentType(ContentType.JSON).body("{\"scenarioId\":\"antrag-anlegen\"}")
                .post("/api/runs").then().statusCode(401);
        given().get("/api/runs/x").then().statusCode(401);
    }

    @Test
    void unknownScenarioAndMissingIdAreRejected() {
        auth().contentType(ContentType.JSON).body("{\"scenarioId\":\"does-not-exist\"}")
                .post("/api/runs").then().statusCode(404);
        auth().contentType(ContentType.JSON).body("{}").post("/api/runs").then().statusCode(400);
        auth().get("/api/runs/does-not-exist").then().statusCode(404);
    }

    @Test
    void scenarioWithoutCodeCannotBeStarted() {
        auth().contentType(ContentType.JSON).body("{\"scenarioId\":\"without-code\"}")
                .post("/api/runs").then().statusCode(409);
    }

    @Test
    void passedRunDeliversStepsAndStatus() {
        String id = start("antrag-anlegen");

        Response r = awaitFinished(id);

        r.then().body("run.status", equalTo("passed"))
                .body("run.scenarioId", equalTo("antrag-anlegen"))
                .body("run.packageVersion", equalTo("1.2.3"))
                .body("run.name", equalTo("Maria"))
                .body("run.errorClass", nullValue())
                .body("run.finishedAt", notNullValue())
                .body("steps.name", hasItem("Antrag anlegen"))
                .body("steps.status", equalTo(java.util.List.of("started", "ok")));
    }

    @Test
    void historyShowsNameVersionsAndResultNewestFirst() {
        String first = start("antrag-anlegen");
        awaitFinished(first);
        String second = auth().contentType(ContentType.JSON)
                .body("{\"scenarioId\":\"antrag-genehmigen\",\"name\":\"  \"}")
                .post("/api/runs").then().statusCode(202).extract().path("id");
        awaitFinished(second);

        var history = auth().get("/api/runs/history").then().statusCode(200)
                .body("[0].id", equalTo(second))
                .body("[0].name", nullValue())
                .body("[0].status", equalTo("failed"))
                .body("[0].scenarioVersion", org.hamcrest.Matchers.matchesPattern("[0-9a-f]{12}"))
                .body("[0].packageVersion", equalTo("1.2.3"))
                .body("[1].id", equalTo(first))
                .body("[1].name", equalTo("Maria"))
                .body("[1].finishedAt", notNullValue())
                .extract().response();
        assertTrue(!history.path("[0].scenarioVersion").equals(history.path("[1].scenarioVersion")));
    }

    @Test
    void tooLongNameIsRejected() {
        auth().contentType(ContentType.JSON)
                .body("{\"scenarioId\":\"antrag-anlegen\",\"name\":\"" + "x".repeat(101) + "\"}")
                .post("/api/runs").then().statusCode(400);
    }

    @Test
    void historyLimitsCountAndRequiresAccess() {
        auth().get("/api/runs/history?limit=1").then().statusCode(200).body("$", hasSize(1));
        auth().get("/api/runs/history?limit=-5").then().statusCode(200).body("$", hasSize(1));
        given().get("/api/runs/history").then().statusCode(401);
    }

    @Test
    void assertionFailureIsStoredWithErrorClass() {
        Response r = awaitFinished(start("antrag-genehmigen"));

        r.then().body("run.status", equalTo("failed"))
                .body("run.errorClass", equalTo("assertion"))
                .body("run.errorMessage", equalTo("Status differs"));
    }

    @Test
    void crashedProcessIsToolError() {
        awaitFinished(start("crash")).then()
                .body("run.status", equalTo("failed"))
                .body("run.errorClass", equalTo("tool"))
                .body("run.errorMessage", containsString("Exit-Code 3"));
    }

    @Test
    void timeLimitEndsRunAsEnvironmentError() {
        awaitFinished(start("hangs")).then()
                .body("run.errorClass", equalTo("environment"))
                .body("run.errorMessage", equalTo("Zeitlimit überschritten"));
    }

    @Test
    void violatedInterfaceVersionIsToolError() {
        awaitFinished(start("protocol-violation")).then()
                .body("run.errorClass", equalTo("tool"))
                .body("run.errorMessage", containsString("Version"));
    }

    @Test
    void sseDeliversStatusAndStepsUntilEnd() {
        String id = start("antrag-anlegen");

        String sse = events(id);

        assertTrue(sse.contains("event:step") || sse.contains("event: step"), sse);
        assertTrue(sse.contains("\"status\":\"waiting\""), sse);
        assertTrue(sse.contains("\"status\":\"running\""), sse);
        assertTrue(sse.contains("\"name\":\"Antrag anlegen\""), sse);
        assertTrue(sse.contains("free output of the scenario"), sse);
        assertTrue(sse.contains("warning on stderr"), sse);
        assertTrue(sse.indexOf("\"status\":\"running\"") < sse.indexOf("\"status\":\"passed\""), sse);
        assertTrue(sse.trim().endsWith("}"), "The stream ends with the final status: " + sse);
        assertTrue(sse.lastIndexOf("\"status\":\"passed\"") > sse.lastIndexOf("\"name\":\"Antrag anlegen\""), sse);
    }

    @Test
    void sseOfFinishedRunIsReplayedCompletely() {
        String id = start("antrag-genehmigen");
        awaitFinished(id);

        String sse = events(id);

        assertTrue(sse.contains("\"status\":\"failed\""), sse);
        assertTrue(sse.contains("\"errorClass\":\"assertion\""), sse);
    }

    @Test
    void latestRunPerScenarioIsDelivered() {
        start("antrag-genehmigen");
        String newest = start("antrag-genehmigen");
        awaitFinished(newest);

        var response = auth().get("/api/runs/latest").then().statusCode(200).extract().response();

        java.util.List<java.util.Map<String, Object>> runs = response.path("findAll { it.scenarioId == 'antrag-genehmigen' }");
        assertEquals(1, runs.size());
        assertEquals(newest, runs.get(0).get("id"));
        assertEquals("failed", runs.get(0).get("status"));
        given().get("/api/runs/latest").then().statusCode(401);
    }

    @Test
    void sseForUnknownRunIs404() {
        auth().accept("text/event-stream").get("/api/runs/does-not-exist/events").then().statusCode(404);
    }

    @Test
    void onlyOneRunAtATimeOthersWaitInOrder() {
        String first = start("slow");
        String second = start("antrag-anlegen");

        assertEquals("waiting", auth().get("/api/runs/" + second).path("run.status"));
        Response firstResult = awaitFinished(first);
        Response secondResult = awaitFinished(second);

        Instant firstEnd = Instant.parse(firstResult.path("run.finishedAt"));
        Instant secondStart = Instant.parse(secondResult.path("run.startedAt"));
        assertTrue(!secondStart.isBefore(firstEnd), "Second run started before the first one ended");
    }

    private static void awaitStatus(String id, String status) {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(20));
        while (Instant.now().isBefore(deadline)) {
            Response r = auth().get("/api/runs/" + id);
            // "running" only applies once the child process has reported its first step
            if (status.equals(r.path("run.status"))
                    && (!status.equals("running") || !r.<java.util.List<?>>path("steps").isEmpty())) {
                return;
            }
            try {
                Thread.sleep(25);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        }
        throw new AssertionError("Run " + id + " never reached status " + status);
    }

    @Test
    void queueShowsCurrentRunAndWaitingRuns() {
        String first = start("hangs");
        awaitStatus(first, "running");
        String second = start("antrag-anlegen");
        String third = start("antrag-genehmigen");

        auth().get("/api/runs/queue").then().statusCode(200)
                .body("current.id", equalTo(first))
                .body("waiting.id", equalTo(java.util.List.of(second, third)))
                .body("waiting.status", equalTo(java.util.List.of("waiting", "waiting")));
        given().get("/api/runs/queue").then().statusCode(401);

        auth().post("/api/runs/" + first + "/abort").then().statusCode(202);
        awaitFinished(third);
        auth().get("/api/runs/queue").then().body("current", nullValue()).body("waiting", hasSize(0));
    }

    @Test
    void abortEndsRunningRunKeepingRunLog() {
        String id = start("hangs");
        awaitStatus(id, "running");

        auth().post("/api/runs/" + id + "/abort").then().statusCode(202);

        Response r = awaitFinished(id);
        r.then().body("run.status", equalTo("failed"))
                .body("run.errorMessage", equalTo("Vom Nutzer abgebrochen"))
                .body("run.errorClass", equalTo("abort"))
                .body("run.startedAt", notNullValue())
                .body("steps.name", hasItem("Hangs"));
        String sse = events(id);
        assertTrue(sse.contains("\"status\":\"waiting\"") && sse.contains("\"status\":\"running\""), sse);
        assertTrue(sse.contains("Vom Nutzer abgebrochen"), sse);
        assertTrue(sse.contains("\"errorClass\":\"abort\""), sse);
    }

    @Test
    void abortOfWaitingRunNeverStartsIt() {
        String first = start("hangs");
        awaitStatus(first, "running");
        String second = start("antrag-anlegen");

        auth().post("/api/runs/" + second + "/abort").then().statusCode(202);

        auth().get("/api/runs/" + second).then().body("run.status", equalTo("failed"))
                .body("run.errorMessage", equalTo("Vom Nutzer abgebrochen"))
                .body("run.errorClass", equalTo("abort"))
                .body("run.startedAt", nullValue());
        auth().get("/api/runs/queue").then().body("waiting", hasSize(0));
        auth().post("/api/runs/" + first + "/abort").then().statusCode(202);
        awaitFinished(first);
        auth().get("/api/runs/" + second).then().body("run.status", equalTo("failed"))
                .body("run.startedAt", nullValue());
    }

    @Test
    void abortDoesNotTriggerUndo() {
        String id = start("hangs");
        awaitStatus(id, "running");
        auth().post("/api/runs/" + id + "/abort").then().statusCode(202);
        awaitFinished(id);

        String sse = events(id);

        assertTrue(!sse.contains("undo"), sse);
        assertTrue(sse.lastIndexOf("event:status") > sse.lastIndexOf("event:step")
                || sse.lastIndexOf("event: status") > sse.lastIndexOf("event: step"), sse);
    }

    @Test
    void abortOfFinishedOrUnknownRunsIsRejected() {
        String id = start("antrag-anlegen");
        awaitFinished(id);

        auth().post("/api/runs/" + id + "/abort").then().statusCode(409);
        auth().post("/api/runs/does-not-exist/abort").then().statusCode(404);
        given().post("/api/runs/" + id + "/abort").then().statusCode(401);
    }

    @Test
    void childProcessGetsRunEnvironmentWithoutBackendSecrets() {
        String id = start("environment");
        awaitFinished(id);

        String sse = events(id);

        assertTrue(sse.contains("BASIS_RUN_ID=" + id), sse);
        assertTrue(sse.contains("BASIS_APP_URL=https://app.test.example/portal"), sse);
        assertTrue(sse.contains("BASIS_AUTH_PASSWORD=-"), sse);
        assertTrue(sse.contains("BASIS_ARTIFACTS=on"), sse);
    }

    @Test
    void sessionsDirectoryIsReadableOnlyByContainerUser() throws Exception {
        String id = start("environment");
        awaitFinished(id);

        Path sessions = Path.of(ConfigProvider.getConfig().getValue("basis.data.path", String.class), "sessions");

        assertEquals("rwx------", PosixFilePermissions.toString(Files.getPosixFilePermissions(sessions)));
    }

    @Test
    void loopbackAcceptsOnlyTokenOfRunningRun() {
        String id = start("loopback");

        Response r = awaitFinished(id);

        r.then().body("run.status", equalTo("passed"))
                .body("steps.name", hasItem("Via loopback"));
        // The token is invalid after the run.
        given().contentType(ContentType.JSON)
                .header("Authorization", "Bearer irgendwas")
                .body("{\"basis\":1,\"type\":\"step\",\"name\":\"x\",\"status\":\"ok\"}")
                .post("/internal/runs/" + id + "/events").then().statusCode(401);
    }

    @Test
    void undoEntriesAppearInRunLogAndLiveStream() {
        String id = start("undo");

        awaitFinished(id).then().body("run.status", equalTo("passed"));

        auth().get("/api/runs/" + id + "/run-log").then().statusCode(200)
                .body("size()", equalTo(2))
                .body("[0].nr", equalTo(1))
                .body("[0].objectType", equalTo("antrag"))
                .body("[0].id", equalTo("4711"))
                .body("[0].handler", equalTo("undo/antrag.ts"))
                .body("[0].params.antragId", equalTo("4711"))
                .body("[1].objectType", equalTo("dokument"))
                .body("[1].params.size()", equalTo(0));
        String sse = events(id);
        assertTrue(sse.contains("event:undo") || sse.contains("event: undo"), sse);
        assertTrue(sse.contains("\"handler\":\"undo/dokument.ts\""), sse);
        given().get("/api/runs/" + id + "/run-log").then().statusCode(401);
        auth().get("/api/runs/does-not-exist/run-log").then().statusCode(404);
    }

    private static String start(String scenarioId, boolean dataMode) {
        return auth().contentType(ContentType.JSON)
                .body("{\"scenarioId\":\"" + scenarioId + "\",\"dataMode\":" + dataMode + "}")
                .post("/api/runs").then().statusCode(202).extract().path("id");
    }

    @Test
    void inDataModeRunEndsAtDataReadyAndReportsResults() {
        String id = start("data", true);

        awaitFinished(id).then()
                .body("run.status", equalTo("passed"))
                .body("run.dataMode", equalTo(true))
                .body("steps.name", contains("Daten anlegen"))
                .body("results.size()", equalTo(3))
                .body("results[0].kind", equalTo("id"))
                .body("results[0].name", equalTo("Antrag"))
                .body("results[0].value", equalTo("4711"))
                .body("results[1].kind", equalTo("login"))
                .body("results[2].kind", equalTo("link"))
                .body("results[2].value", equalTo("https://app.example/antraege/4711"));
        String sse = events(id);
        assertTrue(sse.contains("event:result") || sse.contains("event: result"), sse);
        assertTrue(sse.contains("BASIS_DATA_MODE=1"), sse);
        assertTrue(!sse.contains("Antrag einreichen"), sse);
    }

    @Test
    void inNormalModeScenarioContinues() {
        String id = start("data");

        awaitFinished(id).then()
                .body("run.status", equalTo("passed"))
                .body("run.dataMode", equalTo(false))
                .body("steps.name", contains("Daten anlegen", "Antrag einreichen"))
                .body("results.size()", equalTo(3));
        assertTrue(events(id).contains("BASIS_DATA_MODE=-"));
    }

    @Test
    void dataModeFalseInManifestRejectsDataMode() {
        auth().contentType(ContentType.JSON).body("{\"scenarioId\":\"without-data-mode\",\"dataMode\":true}")
                .post("/api/runs").then().statusCode(400);
        String id = start("without-data-mode");
        awaitFinished(id).then().body("run.status", equalTo("passed")).body("run.dataMode", equalTo(false));
    }

    @Test
    void scenariosReportDataMode() {
        auth().get("/api/scenarios").then().statusCode(200)
                .body("find { it.id == 'data' }.dataMode", equalTo(true))
                .body("find { it.id == 'without-data-mode' }.dataMode", equalTo(false));
    }

    @Test
    void undoEndpointRequiresTokenAndLimitsBody() {
        String id = start("slow");
        String body = "{\"basis\":1,\"objectType\":\"t\",\"id\":\"1\",\"handler\":\"h\"}";
        given().contentType(ContentType.JSON).body(body).post("/internal/runs/" + id + "/undo").then().statusCode(401);
        given().contentType(ContentType.JSON).header("Authorization", "Bearer x").body(body)
                .post("/internal/runs/" + id + "/undo").then().statusCode(401);
        awaitFinished(id);
        assertEquals(0, ((java.util.List<?>) auth().get("/api/runs/" + id + "/run-log").path("$")).size());

        String upper = "{\"basis\":1,\"objectType\":\"t\",\"id\":\"1\",\"handler\":\"h\",\"params\":{\"x\":\""
                + "x".repeat(1_200_000) + "\"}}";
        // The server rejects the body before reading it and disconnects; depending on timing the client sees 413 or an
        // abort.
        try {
            given().contentType(ContentType.JSON).body(upper).post("/internal/runs/" + id + "/undo").then()
                    .statusCode(413);
        } catch (Exception e) {
            assertTrue(e instanceof java.net.SocketException || e.getCause() instanceof java.net.SocketException, e.toString());
        }
    }

    @Test
    void loopbackWithoutOrWithUnknownTokenIsRejected() {
        String body = "{\"basis\":1,\"type\":\"start\"}";
        given().contentType(ContentType.JSON).body(body).post("/internal/runs/unbekannt/events")
                .then().statusCode(401);
        given().contentType(ContentType.JSON).header("Authorization", "Bearer x").body(body)
                .post("/internal/runs/unbekannt/events").then().statusCode(401);
        given().contentType(ContentType.JSON).header("Authorization", "Basic dGVzdGVyOnMzY3JldC1iYXNpYw==")
                .body(body).post("/internal/runs/unbekannt/events").then().statusCode(401);
    }

    @Test
    void onlyTokenProtectedLoopbackEndpointsLiveUnderInternal() {
        String body = "{\"basis\":1,\"type\":\"start\"}";
        for (String path : new String[] {"/internal/runs/x/events", "/internal/runs/x/undo"}) {
            given().contentType(ContentType.JSON).body(body).post(path).then().statusCode(401);
        }
        for (String path : new String[] {"/internal", "/internal/runs/x", "/internal/runs/x/events",
                "/internal/runs/x/undo", "/internal/status", "/internal/config"}) {
            int status = given().get(path).then().extract().statusCode();
            assertTrue(status == 404 || status == 405, path + " returned " + status);
        }
    }

    @Test
    void manifestPersonasGoToRuntime() {
        String id = start("environment");
        awaitFinished(id);

        assertTrue(events(id).contains("BASIS_PERSONAS_DECLARED=[\\\"antragsteller\\\"]"), events(id));
    }

    @Test
    void eventStreamIsNotPublicAndHealthStaysOpen() {
        given().get("/q/health").then().statusCode(200);
        given().get("/api/runs/x/events").then().statusCode(401);
    }
}
