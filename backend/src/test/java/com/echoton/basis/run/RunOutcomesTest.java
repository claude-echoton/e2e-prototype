package com.echoton.basis.run;

import static com.echoton.basis.run.ErrorClass.ABORT;
import static com.echoton.basis.run.ErrorClass.ASSERTION;
import static com.echoton.basis.run.ErrorClass.ENVIRONMENT;
import static com.echoton.basis.run.ErrorClass.TOOL;
import static com.echoton.basis.run.RunStatus.FAILED;
import static com.echoton.basis.run.RunStatus.PASSED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Named.named;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import com.echoton.basis.run.RunOutcomes.Cause;
import com.echoton.basis.run.RunOutcomes.Observed;
import com.echoton.basis.run.RunOutcomes.Outcome;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** Derivation of the outcome without a child process; the contract test reads the same fixtures as the runtime. */
class RunOutcomesTest {

    private static final String CONTRACT = "../contract/v1/";

    private static final RuntimeEvent END_OK = event("{\"basis\":1,\"type\":\"end\",\"status\":\"passed\"}");
    private static final RuntimeEvent END_ASSERTION = event("{\"basis\":1,\"type\":\"end\",\"status\":\"failed\","
            + "\"error\":{\"errorClass\":\"assertion\",\"message\":\"Status weicht ab\"}}");

    private static final Outcome PASS = new Outcome(PASSED, null, null);
    private static final Outcome ABORTED = new Outcome(FAILED, ABORT, "Vom Nutzer abgebrochen");
    private static final Outcome TIME_LIMIT = new Outcome(FAILED, ENVIRONMENT, "Zeitlimit überschritten");
    private static final Outcome VIOLATION = new Outcome(FAILED, TOOL, "Schnittstelle zur Runtime verletzt: Version");
    private static final Outcome REPORTED = new Outcome(FAILED, ASSERTION, "Status weicht ab");
    private static final Outcome NO_RESULT = new Outcome(FAILED, TOOL, "Testprozess hat kein Ergebnis gemeldet");
    private static final Outcome INTERRUPTED = new Outcome(FAILED, TOOL, "Lauf wurde unterbrochen");
    private static final Outcome NOT_EXECUTABLE = new Outcome(FAILED, TOOL, "Testprozess nicht ausführbar: kaputt");
    private static final Outcome MISSING = new Outcome(FAILED, ENVIRONMENT, "Voraussetzung nicht erfüllt: a; b");

    private static RuntimeEvent event(String line) {
        return EventParser.read(line).orElseThrow();
    }

    private static Observed observed(RuntimeEvent end) {
        return new Observed(end, null, false);
    }

    private static Observed timedOut(RuntimeEvent end) {
        return new Observed(end, null, true);
    }

    private static Observed violated(RuntimeEvent end) {
        return new Observed(end, "Version", false);
    }

    private static Cause exited(Observed observed, Integer exitCode) {
        return new Cause.ProcessEnded(observed, exitCode);
    }

    private static Cause crashed(Observed observed) {
        return new Cause.NotExecutable(observed, "kaputt");
    }

    private static Arguments row(String situation, Cause cause, Outcome expected) {
        return arguments(named(situation, cause), expected);
    }

    static Stream<Arguments> withoutAbort() {
        return Stream.of(
                row("passed", exited(observed(END_OK), 0), PASS),
                row("reported failure", exited(observed(END_ASSERTION), 1), REPORTED),
                row("time limit", exited(timedOut(null), null), TIME_LIMIT),
                row("time limit beats end", exited(timedOut(END_OK), null), TIME_LIMIT),
                row("time limit beats violation", exited(new Observed(null, "Version", true), null), TIME_LIMIT),
                row("protocol violation beats end", exited(violated(END_OK), 0), VIOLATION),
                row("no end, failing exit code", exited(observed(null), 3),
                        new Outcome(FAILED, TOOL, "Testprozess ohne Ergebnis beendet (Exit-Code 3)")),
                row("no end, exit code 0", exited(observed(null), 0), NO_RESULT),
                row("passed with failing exit code", exited(observed(END_OK), 1),
                        new Outcome(FAILED, TOOL, "Lauf als bestanden gemeldet, Prozess endete mit Exit-Code 1")),
                row("missing prerequisites", new Cause.MissingPrerequisites(List.of("a", "b")), MISSING),
                row("nothing to undo", new Cause.NothingToUndo(), PASS),
                row("interrupted", new Cause.Interrupted(Observed.NOTHING), INTERRUPTED),
                row("interrupted despite end", new Cause.Interrupted(observed(END_OK)), INTERRUPTED),
                row("not executable", crashed(Observed.NOTHING), NOT_EXECUTABLE),
                row("not executable despite end", crashed(observed(END_OK)), NOT_EXECUTABLE));
    }

    static Stream<Arguments> withAbort() {
        return Stream.of(
                row("waiting run", new Cause.AbortedWhileWaiting(), ABORTED),
                row("no end", exited(observed(null), 137), ABORTED),
                row("no end, time limit", exited(timedOut(null), null), ABORTED),
                row("no end, protocol violation", exited(violated(null), 137), ABORTED),
                row("missing prerequisites", new Cause.MissingPrerequisites(List.of("a")), ABORTED),
                row("nothing to undo", new Cause.NothingToUndo(), ABORTED),
                row("no end, interrupted", new Cause.Interrupted(Observed.NOTHING), ABORTED),
                row("no end, not executable", crashed(Observed.NOTHING), ABORTED),
                row("end, time limit", exited(timedOut(END_OK), null), TIME_LIMIT),
                row("end, protocol violation", exited(violated(END_OK), 0), VIOLATION),
                row("end passed, process killed", exited(observed(END_OK), 137), PASS),
                row("end failed, process killed", exited(observed(END_ASSERTION), 137), REPORTED),
                row("end, then interrupted", new Cause.Interrupted(observed(END_OK)), PASS),
                row("end, then not executable", crashed(observed(END_ASSERTION)), REPORTED),
                row("end, time limit, then not executable", crashed(timedOut(END_OK)), TIME_LIMIT),
                row("end, violation, then interrupted", new Cause.Interrupted(violated(END_OK)), VIOLATION));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource
    void withoutAbort(Cause cause, Outcome expected) {
        assertEquals(expected, RunOutcomes.derive(cause, false));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource
    void withAbort(Cause cause, Outcome expected) {
        assertEquals(expected, RunOutcomes.derive(cause, true));
    }

    @Test
    void contractFixtureContainsOnlyValidEventsAndEndsWithAssertion() throws IOException {
        List<String> lines = Files.readAllLines(Path.of(CONTRACT + "reporter-events.jsonl"));

        List<RuntimeEvent> events = lines.stream().map(RunOutcomesTest::event).toList();

        assertEquals(EventType.START, events.get(0).type());
        assertEquals(EventType.STEP, events.get(1).type());
        Outcome outcome = RunOutcomes.derive(exited(observed(events.get(events.size() - 1)), 1), false);
        assertEquals(new Outcome(FAILED, ASSERTION, "<message>"), outcome);
    }
}
