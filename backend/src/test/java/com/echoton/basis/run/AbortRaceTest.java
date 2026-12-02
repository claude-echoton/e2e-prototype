package com.echoton.basis.run;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.Test;

/** An abort that arrives while the outcome of a run is being committed. */
@QuarkusTest
class AbortRaceTest {

    @Inject
    RunOrchestrator orchestrator;
    @Inject
    RunRepository runs;

    private static void await(String what, BooleanSupplier condition) throws InterruptedException {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(30));
        while (!condition.getAsBoolean()) {
            if (Instant.now().isAfter(deadline)) {
                throw new AssertionError("Timed out waiting for " + what);
            }
            Thread.sleep(10);
        }
    }

    private static boolean workerBlockedInCommit() {
        return Thread.getAllStackTraces().entrySet().stream()
                .anyMatch(t -> t.getKey().getName().equals("run-worker")
                        && t.getKey().getState() == Thread.State.BLOCKED
                        && Arrays.stream(t.getValue()).anyMatch(f -> f.getClassName().equals(RunRepository.class.getName())
                                && f.getMethodName().equals("finish")));
    }

    @Test
    void acknowledgedAbortIsPartOfTheOutcome() throws InterruptedException {
        String id = given().auth().preemptive().basic("tester", "s3cret-basic").contentType(ContentType.JSON)
                .body("{\"scenarioId\":\"hangs\"}").post("/api/runs").then().statusCode(202).extract().path("id");
        await("the step of the child process",
                () -> runs.eventsAfter(id, 0).stream().anyMatch(e -> e.is(EventType.STEP)));

        AtomicReference<RunOrchestrator.AbortOutcome> acknowledged = new AtomicReference<>();
        Thread abort = new Thread(() -> acknowledged.set(orchestrator.abort(id)), "abort-race");
        // Holding the write lock parks the worker inside the commit once the child process is gone
        synchronized (RunRepository.SEQUENCE_LOCK) {
            ProcessHandle.current().descendants().forEach(ProcessHandle::destroyForcibly);
            await("the commit of the outcome", AbortRaceTest::workerBlockedInCommit);
            abort.start();
            await("the abort", () -> abort.getState() == Thread.State.BLOCKED
                    || abort.getState() == Thread.State.TERMINATED);
        }
        abort.join();
        await("the end of the run", () -> runs.load(id).orElseThrow().status().finished());

        boolean outcomeIsAbort = runs.load(id).orElseThrow().errorClass() == ErrorClass.ABORT;
        assertEquals(acknowledged.get() == RunOrchestrator.AbortOutcome.ABORTED, outcomeIsAbort,
                "abort answered " + acknowledged.get());
    }
}
