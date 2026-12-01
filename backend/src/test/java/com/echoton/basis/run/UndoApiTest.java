package com.echoton.basis.run;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * API seam test for undo runs. The child process is {@code fake-runner.mjs}: in undo mode it reports a result per
 * entry according to {@code params.behavior}. The tests create the runs with a run log directly in SQLite. That
 * matches the state after a restart, because the undo only reads the database.
 */
@QuarkusTest
class UndoApiTest {

    @Inject
    RunRepository runs;
    @Inject
    RunLogRepository runLog;
    @Inject
    RunOrchestrator orchestrator;
    @Inject
    ObjectMapper json;

    private static io.restassured.specification.RequestSpecification auth() {
        return given().auth().preemptive().basic("tester", "s3cret-basic");
    }

    private static Response awaitFinished(String id) {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(30));
        while (Instant.now().isBefore(deadline)) {
            Response r = auth().get("/api/runs/" + id);
            String status = r.path("run.status");
            if (status.equals("passed") || status.equals("failed")) {
                return r;
            }
            pause();
        }
        throw new AssertionError("Run " + id + " did not finish in time");
    }

    private static void awaitRunning(String id) {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(20));
        while (Instant.now().isBefore(deadline)) {
            if ("running".equals(auth().get("/api/runs/" + id).path("run.status"))) {
                return;
            }
            pause();
        }
        throw new AssertionError("Run " + id + " never reached status running");
    }

    private static void pause() {
        try {
            Thread.sleep(25);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String events(String id) {
        return auth().accept("text/event-stream").get("/api/runs/" + id + "/events").then().statusCode(200)
                .extract().asString();
    }

    /** A finished run with a run log, one entry per behavior of the fake runner. */
    private String finishedRun(RunStatus status, String... behavior) {
        String id = UUID.randomUUID().toString();
        runs.create(new Run(id, "antrag-anlegen", "abc", "1.2.3", null, false, RunStatus.WAITING, null, null, Instant.now(),
                null, null));
        for (int i = 0; i < behavior.length; i++) {
            runLog.append(id, "antrag", "A" + (i + 1), "undo/antrag.ts",
                    json.createObjectNode().put("behavior", behavior[i]), Instant.now());
        }
        runs.finish(id, status, null, status == RunStatus.PASSED ? null : "Vom Nutzer abgebrochen",
                Instant.now());
        return id;
    }

    private static String startUndo(String id) {
        return auth().post("/api/runs/" + id + "/undo").then().statusCode(202)
                .header("Location", containsString("/api/runs/")).body("mode", equalTo("undo"))
                .body("undoOf", equalTo(id)).extract().path("id");
    }

    @Test
    void undoRequiresAccess() {
        given().post("/api/runs/x/undo").then().statusCode(401);
        given().post("/api/runs/x/undo/discard").then().statusCode(401);
        given().get("/api/runs/open-undo").then().statusCode(401);
    }

    @Test
    void undoRevertsObjectsInReverseOrderAndReportsResultPerObject() {
        String id = finishedRun(RunStatus.PASSED, "ok", "deviating", "ok");

        String undo = startUndo(id);
        Response r = awaitFinished(undo);

        r.then().body("run.status", equalTo("passed")).body("run.mode", equalTo("undo"))
                .body("run.scenarioId", equalTo("antrag-anlegen"));
        auth().get("/api/runs/" + id + "/run-log").then()
                .body("status", equalTo(List.of("reverted", "skipped", "reverted")))
                .body("[1].message", equalTo("deviating"))
                .body("[0].message", nullValue());
        String sse = events(undo);
        assertTrue(sse.contains("event:undo-result") || sse.contains("event: undo-result"), sse);
        assertTrue(sse.indexOf("\"nr\":3") < sse.indexOf("\"nr\":2") && sse.indexOf("\"nr\":2") < sse.indexOf("\"nr\":1"),
                sse);
        auth().get("/api/runs/open-undo").then().body("run.id", not(hasItem(id)));
    }

    @Test
    void failedCounterStepKeepsEntryOpenAndFailsUndoRun() {
        String id = finishedRun(RunStatus.PASSED, "ok", "error");

        Response r = awaitFinished(startUndo(id));

        r.then().body("run.status", equalTo("failed")).body("run.errorClass", equalTo("assertion"));
        auth().get("/api/runs/" + id + "/run-log").then()
                .body("status", equalTo(List.of("reverted", "failed")));
        auth().get("/api/runs/open-undo").then().body("find { it.run.id == '" + id + "' }.open", equalTo(1));

        // A second undo only repeats the failed entry
        String repetition = startUndo(id);
        awaitFinished(repetition);
        String sse = events(repetition);
        assertTrue(sse.contains("\"nr\":2") && !sse.contains("\"nr\":1,"), sse);
    }

    @Test
    void undoWorksForAbortedRunWithoutAutomation() {
        String id = finishedRun(RunStatus.FAILED, "ok");

        // No automatic undo: the entry stays open and appears as a hint
        auth().get("/api/runs/" + id + "/run-log").then().body("[0].status", equalTo("open"));
        auth().get("/api/runs/open-undo").then().statusCode(200)
                .body("find { it.run.id == '" + id + "' }.open", equalTo(1))
                .body("find { it.run.id == '" + id + "' }.run.status", equalTo("failed"));

        awaitFinished(startUndo(id)).then().body("run.status", equalTo("passed"));

        auth().get("/api/runs/" + id + "/run-log").then().body("[0].status", equalTo("reverted"));
    }

    @Test
    void undoOfInterruptedRunAfterBackendRestart() {
        String id = UUID.randomUUID().toString();
        runs.create(new Run(id, "antrag-anlegen", "abc", "1.2.3", null, false, RunStatus.WAITING, null, null, Instant.now(),
                null, null));
        runs.markRunning(id, Instant.now());
        runLog.append(id, "antrag", "A1", "undo/antrag.ts", json.createObjectNode(), Instant.now());

        // Backend startup finishes interrupted runs, afterwards the undo only reads SQLite
        orchestrator.onStart(null);

        auth().get("/api/runs/" + id).then().body("run.status", equalTo("failed"));
        awaitFinished(startUndo(id)).then().body("run.status", equalTo("passed"));
        auth().get("/api/runs/" + id + "/run-log").then().body("[0].status", equalTo("reverted"));
    }

    @Test
    void undoAfterRealRunWithRegistrationsViaRuntime() {
        String id = auth().contentType(ContentType.JSON).body("{\"scenarioId\":\"undo\"}").post("/api/runs")
                .then().statusCode(202).extract().path("id");
        awaitFinished(id).then().body("run.status", equalTo("passed"));
        auth().get("/api/runs/open-undo").then().body("find { it.run.id == '" + id + "' }.open", equalTo(2));

        awaitFinished(startUndo(id)).then().body("run.status", equalTo("passed"));

        auth().get("/api/runs/" + id + "/run-log").then()
                .body("status", equalTo(List.of("reverted", "reverted")));
    }

    @Test
    void undoIsRejectedIfRunUnknownStillRunningOrWithoutOpenEntries() {
        auth().post("/api/runs/does-not-exist/undo").then().statusCode(404);

        String running = auth().contentType(ContentType.JSON).body("{\"scenarioId\":\"hangs\"}").post("/api/runs")
                .then().statusCode(202).extract().path("id");
        awaitRunning(running);
        auth().post("/api/runs/" + running + "/undo").then().statusCode(409);
        auth().post("/api/runs/" + running + "/abort").then().statusCode(202);
        awaitFinished(running);
        // Finished, but without run log
        auth().post("/api/runs/" + running + "/undo").then().statusCode(409);

        String resolved = finishedRun(RunStatus.PASSED, "ok");
        awaitFinished(startUndo(resolved));
        auth().post("/api/runs/" + resolved + "/undo").then().statusCode(409);
    }

    @Test
    void undoRunCannotBeRevertedAgain() {
        String id = finishedRun(RunStatus.PASSED, "ok");
        String undo = startUndo(id);
        awaitFinished(undo);

        auth().post("/api/runs/" + undo + "/undo").then().statusCode(409);
        auth().post("/api/runs/" + undo + "/undo/discard").then().statusCode(409);
    }

    @Test
    void secondUndoWhileFirstRunsIsConflict() {
        String id = finishedRun(RunStatus.PASSED, "hangs");
        String undo = startUndo(id);
        awaitRunning(undo);

        auth().post("/api/runs/" + id + "/undo").then().statusCode(409);
        auth().post("/api/runs/" + id + "/undo/discard").then().statusCode(409);
        auth().get("/api/runs/queue").then().body("current.id", equalTo(undo))
                .body("current.mode", equalTo("undo"));

        // Aborted undo: the entry stays open and the undo can be started again
        auth().post("/api/runs/" + undo + "/abort").then().statusCode(202);
        awaitFinished(undo).then().body("run.errorMessage", equalTo("Vom Nutzer abgebrochen"));
        auth().get("/api/runs/" + id + "/run-log").then().body("[0].status", equalTo("open"));
        auth().post("/api/runs/" + id + "/undo/discard").then().statusCode(200).body("discarded", equalTo(1));
    }

    @Test
    void openEntriesCanBeDiscardedDeliberately() {
        String id = finishedRun(RunStatus.PASSED, "ok", "ok");
        auth().get("/api/runs/open-undo").then().body("find { it.run.id == '" + id + "' }.open", equalTo(2));

        auth().post("/api/runs/" + id + "/undo/discard").then().statusCode(200).body("discarded", equalTo(2));

        auth().get("/api/runs/" + id + "/run-log").then()
                .body("status", equalTo(List.of("discarded", "discarded")));
        auth().get("/api/runs/open-undo").then().body("run.id", not(hasItem(id)));
        auth().post("/api/runs/" + id + "/undo").then().statusCode(409);
        auth().post("/api/runs/" + id + "/undo/discard").then().statusCode(409);
        auth().post("/api/runs/does-not-exist/undo/discard").then().statusCode(404);
    }

    @Test
    void discardingRunningRunIsConflict() {
        String running = auth().contentType(ContentType.JSON).body("{\"scenarioId\":\"hangs\"}").post("/api/runs")
                .then().statusCode(202).extract().path("id");
        awaitRunning(running);

        auth().post("/api/runs/" + running + "/undo/discard").then().statusCode(409);

        auth().post("/api/runs/" + running + "/abort").then().statusCode(202);
        awaitFinished(running);
    }

    @Test
    void undoRunsDoNotAppearAsLatestRunOfScenario() {
        String id = finishedRun(RunStatus.PASSED, "ok");
        String undo = startUndo(id);
        awaitFinished(undo);

        var latest = auth().get("/api/runs/latest").then().statusCode(200).extract().response();

        List<String> ids = latest.path("id");
        assertTrue(!ids.contains(undo), "The undo run must not displace the scenario run");
        latest.then().body("mode", not(hasItem("undo")));
    }

    @Test
    void undoResultsAreAcceptedOnlyFromUndoRunForOpenEntries() {
        String normal = finishedRun(RunStatus.PASSED, "ok");
        RuntimeEvent result = EventEvaluation.readStrict(
                "{\"basis\":1,\"type\":\"undo-result\",\"nr\":1,\"status\":\"reverted\"}");
        assertThrows(InvalidEventException.class, () -> orchestrator.acceptEvent(normal, result));

        String undo = UUID.randomUUID().toString();
        runs.create(new Run(undo, "antrag-anlegen", "abc", "1.2.3", null, false, RunStatus.WAITING, null, null, Instant.now(),
                null, null, RunMode.UNDO, normal));
        orchestrator.acceptEvent(undo, result);
        assertEquals(UndoStatus.REVERTED, runLog.load(normal).get(0).status());
        // An entry cannot be resolved twice and unknown entries do not exist
        assertThrows(InvalidEventException.class, () -> orchestrator.acceptEvent(undo, result));
        RuntimeEvent unknown = EventEvaluation.readStrict(
                "{\"basis\":1,\"type\":\"undo-result\",\"nr\":9,\"status\":\"reverted\"}");
        assertThrows(InvalidEventException.class, () -> orchestrator.acceptEvent(undo, unknown));
    }

    @Test
    void undoRunWithoutOpenEntriesAtStartIsPassed() {
        String id = finishedRun(RunStatus.PASSED, "hangs");
        String undo = startUndo(id);
        awaitRunning(undo);
        auth().post("/api/runs/" + undo + "/abort").then().statusCode(202);
        awaitFinished(undo);
        runLog.discard(id, Instant.now());

        // The run log is empty when the undo run's turn comes: it ends without a counter-step
        Run empty = runs.load(id).orElseThrow();
        Run run = orchestrator.startUndo(empty).orElseThrow();

        awaitFinished(run.id()).then().body("run.status", equalTo("passed")).body("run.startedAt", notNullValue())
                .body("steps", hasSize(0));
    }
}
