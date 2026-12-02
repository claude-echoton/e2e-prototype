package com.echoton.basis.run;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Tests at the interface of {@link RunEvents} against the real database, without a child process. */
@QuarkusTest
class RunEventsTest {

    private static final String CONTRACT = "../contract/v1/";
    private static final String STEP = "{\"basis\":1,\"type\":\"step\",\"name\":\"Antrag anlegen\",\"status\":\"%s\"%s}";
    private static final String LOG = "{\"basis\":1,\"type\":\"log\",\"source\":\"stdout\",\"text\":\"x\"}";
    private static final String RESULT = "{\"basis\":1,\"type\":\"result\",\"kind\":\"id\",\"name\":\"a\",\"value\":\"b\"}";

    @Inject
    RunEvents events;
    @Inject
    RunRepository runs;
    @Inject
    RunLogRepository runLog;

    private String newRun(RunMode mode, String undoOf) {
        String id = UUID.randomUUID().toString();
        runs.create(new Run(id, "antrag-anlegen", "abc", "1.2.3", null, false, RunStatus.WAITING, null, null,
                Instant.now(), null, null, mode, undoOf));
        return id;
    }

    private String newRun() {
        return newRun(RunMode.RUN, null);
    }

    private long count(String id, String type) {
        return events.after(id, 0).stream().filter(e -> e.type().equals(type)).count();
    }

    @Test
    void contractFixturesAreAcceptedViaLoopback() throws IOException {
        String id = newRun();

        for (String fixture : List.of("loopback-step.json", "loopback-result.json")) {
            events.accept(id, RunEvents.Source.LOOPBACK, Files.readString(Path.of(CONTRACT + fixture)));
        }

        assertEquals("Antrag anlegen", events.project(id).steps().get(0).name());
        assertEquals("https://app.example/antraege/4711", events.project(id).results().get(0).value());
    }

    @Test
    void endIsAcceptedOnlyFromStdout() {
        String id = newRun();
        String end = "{\"basis\":1,\"type\":\"end\",\"status\":\"passed\"}";

        assertThrows(InvalidEventException.class, () -> events.accept(id, RunEvents.Source.LOOPBACK, end));
        assertEquals(0, count(id, "end"));
        assertEquals(EventType.END, events.accept(id, RunEvents.Source.STDOUT, end).orElseThrow().type());
        assertEquals(1, count(id, "end"));
    }

    @Test
    void loopbackRejectsAnythingExceptAValidEvent() {
        String id = newRun();

        for (String body : List.of("not json", "[]", "{\"anderes\":true}", "{\"basis\":2,\"type\":\"start\"}",
                "{\"basis\":1,\"type\":\"unbekannt\"}", "{\"basis\":1,\"type\":\"step\"}")) {
            assertThrows(InvalidEventException.class, () -> events.accept(id, RunEvents.Source.LOOPBACK, body), body);
        }
        assertTrue(assertThrows(InvalidEventException.class,
                () -> events.accept(id, RunEvents.Source.LOOPBACK, "{\"basis\":2,\"type\":\"start\"}"))
                .getMessage().contains("Version"));
        assertTrue(events.after(id, 0).isEmpty());
    }

    @Test
    void stdoutTreatsFreeOutputAsLogLineButRejectsBrokenEvents() {
        String id = newRun();

        for (String free : List.of("Hallo Welt", "{\"anderes\":true}", "{kaputt")) {
            assertTrue(events.accept(id, RunEvents.Source.STDOUT, free).isEmpty());
        }
        assertTrue(events.accept(id, RunEvents.Source.STDOUT, "").isEmpty());
        assertThrows(InvalidEventException.class,
                () -> events.accept(id, RunEvents.Source.STDOUT, "{\"basis\":2,\"type\":\"start\"}"));
        assertThrows(InvalidEventException.class,
                () -> events.accept(id, RunEvents.Source.STDOUT, "{\"basis\":1,\"type\":\"end\",\"status\":\"failed\"}"));

        assertEquals(List.of("Hallo Welt", "{\"anderes\":true}", "{kaputt"),
                events.project(id).logs().stream().map(RunEvents.LogLine::text).toList());
    }

    @Test
    void stderrIsAlwaysALogLineEvenIfItLooksLikeAnEvent() {
        String id = newRun();

        assertTrue(events.accept(id, RunEvents.Source.STDERR, "{\"basis\":1,\"type\":\"end\",\"status\":\"passed\"}")
                .isEmpty());

        assertEquals(0, count(id, "end"));
        assertEquals("stderr", events.project(id).logs().get(0).source());
    }

    @Test
    void resultNeedsValidKindNameAndValue() {
        String id = newRun();

        for (String invalid : List.of(
                "{\"basis\":1,\"type\":\"result\",\"name\":\"a\",\"value\":\"b\"}",
                "{\"basis\":1,\"type\":\"result\",\"kind\":\"geheim\",\"name\":\"a\",\"value\":\"b\"}",
                "{\"basis\":1,\"type\":\"result\",\"kind\":\"id\",\"name\":\" \",\"value\":\"b\"}",
                "{\"basis\":1,\"type\":\"result\",\"kind\":\"id\",\"name\":\"a\"}",
                "{\"basis\":1,\"type\":\"result\",\"kind\":\"id\",\"name\":\"a\",\"value\":5}",
                "{\"basis\":1,\"type\":\"result\",\"kind\":\"id\",\"name\":\"a\",\"value\":\"" + "x".repeat(501) + "\"}",
                "{\"basis\":1,\"type\":\"result\",\"kind\":\"link\",\"name\":\"a\",\"value\":\"javascript:alert(1)\"}")) {
            assertThrows(InvalidEventException.class, () -> events.accept(id, RunEvents.Source.LOOPBACK, invalid),
                    invalid);
        }
        for (String kind : List.of("id", "login")) {
            events.accept(id, RunEvents.Source.LOOPBACK, "{\"basis\":1,\"type\":\"result\",\"kind\":\"" + kind
                    + "\",\"name\":\"a\",\"value\":\"b\"}");
        }
        assertEquals(2, events.project(id).results().size());
    }

    @Test
    void logLimitCountsAllSourcesTogetherAndDiscardsSilently() {
        String id = newRun();

        for (int i = 0; i < RunEvents.MAX_LOG_EVENTS / 2; i++) {
            events.accept(id, RunEvents.Source.LOOPBACK, LOG);
            events.accept(id, RunEvents.Source.STDERR, "line " + i);
        }
        events.accept(id, RunEvents.Source.LOOPBACK, LOG);
        events.accept(id, RunEvents.Source.STDOUT, "one more");
        events.accept(id, RunEvents.Source.STDERR, "and another");

        assertEquals(RunEvents.MAX_LOG_EVENTS, count(id, "log"));
    }

    @Test
    void logLimitIsPerRunAndReleasedAtTheEnd() {
        String id = newRun();
        String other = newRun();
        for (int i = 0; i < RunEvents.MAX_LOG_EVENTS; i++) {
            events.accept(id, RunEvents.Source.STDERR, "line");
        }

        events.accept(other, RunEvents.Source.STDERR, "line");
        events.release(id);
        events.accept(id, RunEvents.Source.STDERR, "after release");

        assertEquals(1, count(other, "log"));
        assertEquals(RunEvents.MAX_LOG_EVENTS + 1, count(id, "log"));
    }

    @Test
    void tooManyResultsAreRejected() {
        String id = newRun();
        for (int i = 0; i < RunEvents.MAX_RESULTS; i++) {
            events.accept(id, RunEvents.Source.LOOPBACK, RESULT);
        }

        assertThrows(InvalidEventException.class, () -> events.accept(id, RunEvents.Source.LOOPBACK, RESULT));

        assertEquals(RunEvents.MAX_RESULTS, events.project(id).results().size());
    }

    @Test
    void undoResultsAreAcceptedOnlyFromUndoRunForOpenEntries() {
        String original = newRun();
        runLog.append(original, "antrag", "4711", "undo/antrag.ts", new ObjectMapper()
                .createObjectNode(), Instant.now());
        String result = "{\"basis\":1,\"type\":\"undo-result\",\"nr\":1,\"status\":\"reverted\"}";
        assertThrows(InvalidEventException.class, () -> events.accept(original, RunEvents.Source.LOOPBACK, result));

        String undo = newRun(RunMode.UNDO, original);
        events.accept(undo, RunEvents.Source.LOOPBACK, result);
        assertEquals(UndoStatus.REVERTED, runLog.load(original).get(0).status());
        // An entry cannot be resolved twice and unknown entries do not exist
        assertThrows(InvalidEventException.class, () -> events.accept(undo, RunEvents.Source.LOOPBACK, result));
        assertThrows(InvalidEventException.class, () -> events.accept(undo, RunEvents.Source.LOOPBACK,
                "{\"basis\":1,\"type\":\"undo-result\",\"nr\":9,\"status\":\"reverted\"}"));
        assertThrows(InvalidEventException.class, () -> events.accept(undo, RunEvents.Source.LOOPBACK,
                "{\"basis\":1,\"type\":\"undo-result\",\"nr\":1,\"status\":\"kaputt\"}"));
    }

    @Test
    void projectionsReadStepsResultsAndLogsInOrder() {
        String id = newRun();
        events.accept(id, RunEvents.Source.LOOPBACK, STEP.formatted("started", ""));
        events.accept(id, RunEvents.Source.LOOPBACK, STEP.formatted("error", ",\"durationMs\":42"));
        events.accept(id, RunEvents.Source.LOOPBACK, RESULT);
        events.accept(id, RunEvents.Source.STDERR, "boom");
        events.accept(id, RunEvents.Source.STDOUT, "hello");

        List<RunEvents.Step> steps = events.project(id).steps();
        assertEquals(List.of("started", "error"), steps.stream().map(RunEvents.Step::status).toList());
        assertNull(steps.get(0).durationMs());
        assertEquals(42L, steps.get(1).durationMs());
        assertEquals(new RunEvents.Result("id", "a", "b"), events.project(id).results().get(0));
        assertEquals(List.of("stderr", "stdout"), events.project(id).logs().stream().map(RunEvents.LogLine::source).toList());
    }

    @Test
    void finalStatusIsRecognisedOnStatusEventsOnly() {
        String id = newRun();
        events.appendStatus(id, RunStatus.RUNNING, null, null);
        events.accept(id, RunEvents.Source.LOOPBACK, STEP.formatted("passed", ""));
        events.appendStatus(id, RunStatus.FAILED, ErrorClass.TOOL, "kaputt");

        List<RunEvent> all = events.after(id, 0);

        assertFalse(RunEvents.isFinalStatus(all.get(0)));
        assertFalse(RunEvents.isFinalStatus(all.get(1)));
        assertTrue(RunEvents.isFinalStatus(all.get(2)));
        assertTrue(all.get(2).data().contains("\"errorMessage\":\"kaputt\""));
    }

    @Test
    void eventTypeKnowsWireValues() {
        assertEquals(EventType.UNDO_RESULT, EventType.from("undo-result"));
        assertEquals("undo-result", EventType.UNDO_RESULT.value());
        assertEquals(EventType.START, EventType.from("start"));
        assertThrows(IllegalArgumentException.class, () -> EventType.from("Step"));
        assertThrows(IllegalArgumentException.class, () -> EventType.from("unknown"));
    }

    @Test
    void projectionBundlesStepsResultsAndLogsOfOneRead() throws Exception {
        String id = newRun();
        events.accept(id, RunEvents.Source.STDOUT, String.format(STEP, "passed", ""));
        events.accept(id, RunEvents.Source.STDOUT, RESULT);
        events.accept(id, RunEvents.Source.STDOUT, LOG);

        RunEvents.Projection projection = events.project(id);

        assertEquals(1, projection.steps().size());
        assertEquals(new RunEvents.Result("id", "a", "b"), projection.results().get(0));
        assertEquals(1, projection.logs().size());
    }

    @Test
    void backendOnlyTypesAreRejectedFromRuntime() {
        String id = newRun();
        for (String type : List.of("status", "undo")) {
            String body = "{\"basis\":1,\"type\":\"" + type + "\",\"status\":\"passed\"}";
            assertThrows(InvalidEventException.class, () -> events.accept(id, RunEvents.Source.LOOPBACK, body));
            assertThrows(InvalidEventException.class, () -> events.accept(id, RunEvents.Source.STDOUT, body));
        }
    }
}
