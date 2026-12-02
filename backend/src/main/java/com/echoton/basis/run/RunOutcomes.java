package com.echoton.basis.run;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.List;

/**
 * Decides and writes how a run ended (outcome, see GLOSSARY "Lauf-Ausgang"). Callers only report what happened;
 * status, error class and message are chosen here.
 */
@ApplicationScoped
public class RunOutcomes {

    /** What was seen of the child process up to the moment the run ended. */
    public record Observed(RuntimeEvent end, String protocolViolation, boolean timedOut) {

        public static final Observed NOTHING = new Observed(null, null, false);
    }

    /** Why a run is over. */
    public sealed interface Cause {

        record AbortedWhileWaiting() implements Cause {
        }

        record MissingPrerequisites(List<String> missing) implements Cause {
        }

        record NothingToUndo() implements Cause {
        }

        /** @param exitCode exit code or {@code null} if the process was killed on the time limit */
        record ProcessEnded(Observed observed, Integer exitCode) implements Cause {
        }

        record Interrupted(Observed observed) implements Cause {
        }

        record NotExecutable(Observed observed, String detail) implements Cause {
        }
    }

    record Outcome(RunStatus status, ErrorClass errorClass, String message) {
    }

    private static final Outcome PASSED = new Outcome(RunStatus.PASSED, null, null);
    private static final Outcome ABORTED = failed(ErrorClass.ABORT, "Vom Nutzer abgebrochen");

    @Inject
    RunRepository repository;

    /** Ends the run; does nothing if it already has an outcome. */
    public void conclude(String runId, Cause cause, boolean abortRequested) {
        write(runId, derive(cause, abortRequested));
    }

    /**
     * Ends all runs that a restart or crash of the backend left unfinished; their stored events are not evaluated.
     * Returns their IDs.
     */
    public List<String> concludeAfterRestart() {
        Outcome outcome = failed(ErrorClass.TOOL, "Backend wurde während des Laufs beendet");
        List<String> ids = repository.unfinished();
        ids.forEach(id -> write(id, outcome));
        return ids;
    }

    private void write(String runId, Outcome outcome) {
        repository.finish(runId, outcome,
                RunEvents.statusEvent(outcome.status(), outcome.errorClass(), outcome.message()), Instant.now());
    }

    static Outcome derive(Cause cause, boolean abortRequested) {
        return switch (cause) {
            case Cause.AbortedWhileWaiting c -> ABORTED;
            case Cause.MissingPrerequisites c -> abortRequested ? ABORTED
                    : failed(ErrorClass.ENVIRONMENT, "Voraussetzung nicht erfüllt: " + String.join("; ", c.missing()));
            case Cause.NothingToUndo c -> abortRequested ? ABORTED : PASSED;
            case Cause.ProcessEnded c -> abortRequested ? afterAbort(c.observed())
                    : evaluate(c.observed(), c.exitCode());
            case Cause.Interrupted c -> abortRequested ? afterAbort(c.observed())
                    : failed(ErrorClass.TOOL, "Lauf wurde unterbrochen");
            case Cause.NotExecutable c -> abortRequested ? afterAbort(c.observed())
                    : failed(ErrorClass.TOOL, "Testprozess nicht ausführbar: " + c.detail());
        };
    }

    /** Without an end event the abort counts. With one it is evaluated without the exit code, which the abort may have caused. */
    private static Outcome afterAbort(Observed observed) {
        return observed.end() == null ? ABORTED : evaluate(observed, null);
    }

    /** Time limit and protocol violation beat the end event; a reported pass with a failing exit code is a tool error. */
    private static Outcome evaluate(Observed observed, Integer exitCode) {
        if (observed.timedOut()) {
            return failed(ErrorClass.ENVIRONMENT, "Zeitlimit überschritten");
        }
        if (observed.protocolViolation() != null) {
            return failed(ErrorClass.TOOL, "Schnittstelle zur Runtime verletzt: " + observed.protocolViolation());
        }
        RuntimeEvent end = observed.end();
        if (end == null) {
            return failed(ErrorClass.TOOL, exitCode != null && exitCode != 0
                    ? "Testprozess ohne Ergebnis beendet (Exit-Code " + exitCode + ")"
                    : "Testprozess hat kein Ergebnis gemeldet");
        }
        if (end.text("status").equals("passed")) {
            return exitCode != null && exitCode != 0
                    ? failed(ErrorClass.TOOL, "Lauf als bestanden gemeldet, Prozess endete mit Exit-Code " + exitCode)
                    : PASSED;
        }
        JsonNode error = end.json().path("error");
        return failed(ErrorClass.from(error.path("errorClass").asText()), error.path("message").asText(""));
    }

    private static Outcome failed(ErrorClass errorClass, String message) {
        return new Outcome(RunStatus.FAILED, errorClass, message);
    }
}
