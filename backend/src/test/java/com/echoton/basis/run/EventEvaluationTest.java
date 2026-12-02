package com.echoton.basis.run;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Seam test at the outcome decision; the contract test reads the same fixtures as the runtime. */
class EventEvaluationTest {

    private static final String CONTRACT = "../contract/v1/";

    private static RuntimeEvent event(String line) {
        return EventParser.read(line).orElseThrow();
    }

    private static final RuntimeEvent END_OK = event("{\"basis\":1,\"type\":\"end\",\"status\":\"passed\"}");
    private static final RuntimeEvent END_ASSERTION = event("{\"basis\":1,\"type\":\"end\",\"status\":\"failed\","
            + "\"error\":{\"errorClass\":\"assertion\",\"message\":\"Status weicht ab\"}}");

    @Test
    void contractFixtureContainsOnlyValidEventsAndEndsWithAssertion() throws IOException {
        List<String> lines = Files.readAllLines(Path.of(CONTRACT + "reporter-events.jsonl"));

        List<RuntimeEvent> events = lines.stream().map(EventEvaluationTest::event).toList();

        assertEquals(EventType.START, events.get(0).type());
        assertEquals(EventType.STEP, events.get(1).type());
        EventEvaluation.Outcome outcome = EventEvaluation.evaluate(
                events.get(events.size() - 1), 1, false, null);
        assertEquals(RunStatus.FAILED, outcome.status());
        assertEquals(ErrorClass.ASSERTION, outcome.errorClass());
        assertEquals("<message>", outcome.message());
    }

    @Test
    void passedRunHasNoErrorClass() {
        EventEvaluation.Outcome e = EventEvaluation.evaluate(END_OK, 0, false, null);
        assertEquals(RunStatus.PASSED, e.status());
        assertNull(e.errorClass());
    }

    @Test
    void errorClassComesFromEndEvent() {
        assertEquals(ErrorClass.ASSERTION, EventEvaluation.evaluate(END_ASSERTION, 1, false, null).errorClass());
    }

    @Test
    void timeLimitIsEnvironmentErrorEvenWithEndEvent() {
        EventEvaluation.Outcome e = EventEvaluation.evaluate(null, null, true, null);
        assertEquals(ErrorClass.ENVIRONMENT, e.errorClass());
        assertEquals("Zeitlimit überschritten", e.message());
    }

    @Test
    void processWithoutEndEventIsToolError() {
        EventEvaluation.Outcome crashed = EventEvaluation.evaluate(null, 3, false, null);
        assertEquals(ErrorClass.TOOL, crashed.errorClass());
        assertTrue(crashed.message().contains("Exit-Code 3"));
        assertEquals(ErrorClass.TOOL, EventEvaluation.evaluate(null, 0, false, null).errorClass());
    }

    @Test
    void passedWithFailingExitCodeIsToolError() {
        assertEquals(RunStatus.FAILED, EventEvaluation.evaluate(END_OK, 1, false, null).status());
    }

    @Test
    void protocolViolationIsToolError() {
        EventEvaluation.Outcome e = EventEvaluation.evaluate(END_OK, 0, false, "Version");
        assertEquals(ErrorClass.TOOL, e.errorClass());
        assertTrue(e.message().contains("Version"));
    }
}
