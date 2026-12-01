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

/** Module seam test at the event evaluation; the contract test reads the same fixtures as the runtime. */
class EventEvaluationTest {

    private static final String CONTRACT = "../contract/v1/";

    private static RuntimeEvent event(String line) {
        return EventEvaluation.read(line).orElseThrow();
    }

    private static final RuntimeEvent END_OK = event("{\"basis\":1,\"type\":\"end\",\"status\":\"passed\"}");
    private static final RuntimeEvent END_ASSERTION = event("{\"basis\":1,\"type\":\"end\",\"status\":\"failed\","
            + "\"error\":{\"errorClass\":\"assertion\",\"message\":\"Status weicht ab\"}}");

    @Test
    void contractFixtureContainsOnlyValidEventsAndEndsWithAssertion() throws IOException {
        List<String> lines = Files.readAllLines(Path.of(CONTRACT + "reporter-ereignisse.jsonl"));

        List<RuntimeEvent> events = lines.stream().map(EventEvaluationTest::event).toList();

        assertEquals("start", events.get(0).type());
        assertEquals("step", events.get(1).type());
        EventEvaluation.Outcome outcome = EventEvaluation.evaluate(
                events.get(events.size() - 1), 1, false, null);
        assertEquals(RunStatus.FAILED, outcome.status());
        assertEquals(ErrorClass.ASSERTION, outcome.errorClass());
        assertEquals("<message>", outcome.message());
    }

    @Test
    void contractFixtureOfLoopbackBodyIsValid() throws IOException {
        RuntimeEvent e = EventEvaluation.readStrict(Files.readString(Path.of(CONTRACT + "loopback-schritt.json")));
        assertEquals("step", e.type());
        assertEquals("Antrag anlegen", e.text("name"));
    }

    @Test
    void contractFixtureOfUndoResultIsValid() throws IOException {
        RuntimeEvent e = EventEvaluation.readStrict(Files.readString(Path.of(CONTRACT + "loopback-undo-ergebnis.json")));
        assertEquals("undo-result", e.type());
        assertEquals("skipped", e.text("status"));
        assertEquals(1, e.json().path("nr").asInt());
    }

    @Test
    void undoResultNeedsNumberAndKnownStatus() {
        for (String body : new String[] { "{\"basis\":1,\"type\":\"undo-result\",\"status\":\"reverted\"}",
                "{\"basis\":1,\"type\":\"undo-result\",\"nr\":1}",
                "{\"basis\":1,\"type\":\"undo-result\",\"nr\":1,\"status\":\"kaputt\"}",
                "{\"basis\":1,\"type\":\"undo-result\",\"nr\":\"1\",\"status\":\"failed\"}" }) {
            assertThrows(InvalidEventException.class, () -> EventEvaluation.readStrict(body), body);
        }
    }

    @Test
    void contractFixtureOfResultBodyIsValid() throws IOException {
        RuntimeEvent e = EventEvaluation.readStrict(Files.readString(Path.of(CONTRACT + "loopback-ergebnis.json")));

        assertEquals("result", e.type());
        assertEquals("link", e.text("kind"));
        assertEquals("https://app.example/antraege/4711", e.text("value"));
    }

    @Test
    void resultNeedsValidKindNameAndValue() {
        for (String invalid : List.of(
                "{\"basis\":1,\"type\":\"result\",\"name\":\"a\",\"value\":\"b\"}",
                "{\"basis\":1,\"type\":\"result\",\"kind\":\"geheim\",\"name\":\"a\",\"value\":\"b\"}",
                "{\"basis\":1,\"type\":\"result\",\"kind\":\"id\",\"name\":\" \",\"value\":\"b\"}",
                "{\"basis\":1,\"type\":\"result\",\"kind\":\"id\",\"name\":\"a\"}",
                "{\"basis\":1,\"type\":\"result\",\"kind\":\"id\",\"name\":\"a\",\"value\":5}",
                "{\"basis\":1,\"type\":\"result\",\"kind\":\"id\",\"name\":\"a\",\"value\":\"" + "x".repeat(501) + "\"}",
                "{\"basis\":1,\"type\":\"result\",\"kind\":\"link\",\"name\":\"a\",\"value\":\"javascript:alert(1)\"}")) {
            assertThrows(InvalidEventException.class, () -> EventEvaluation.readStrict(invalid), invalid);
        }
        for (String kind : List.of("id", "login")) {
            EventEvaluation.readStrict("{\"basis\":1,\"type\":\"result\",\"kind\":\"" + kind
                    + "\",\"name\":\"a\",\"value\":\"b\"}");
        }
    }

    @Test
    void freeOutputIsNoEvent() {
        assertTrue(EventEvaluation.read("Hallo Welt").isEmpty());
        assertTrue(EventEvaluation.read("{\"anderes\":true}").isEmpty());
        assertTrue(EventEvaluation.read("{kaputt").isEmpty());
        assertTrue(EventEvaluation.read("").isEmpty());
    }

    @Test
    void otherVersionIsRejected() {
        InvalidEventException errors = assertThrows(InvalidEventException.class,
                () -> EventEvaluation.read("{\"basis\":2,\"type\":\"start\"}"));
        assertTrue(errors.getMessage().contains("Version"));
    }

    @Test
    void unknownTypeAndIncompleteEventsAreRejected() {
        assertThrows(InvalidEventException.class, () -> EventEvaluation.read("{\"basis\":1,\"type\":\"unbekannt\"}"));
        assertThrows(InvalidEventException.class, () -> EventEvaluation.read("{\"basis\":1,\"type\":\"step\"}"));
        assertThrows(InvalidEventException.class,
                () -> EventEvaluation.read("{\"basis\":1,\"type\":\"end\",\"status\":\"failed\"}"));
        assertThrows(InvalidEventException.class, () -> EventEvaluation.readStrict("[]"));
        assertThrows(InvalidEventException.class, () -> EventEvaluation.readStrict("not json"));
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
