package com.echoton.basis.run;

import com.fasterxml.jackson.databind.JsonNode;

/** Derives status and error class of a run from the end event of the runtime and the process exit. */
public final class EventEvaluation {

    private EventEvaluation() {
    }

    public record Outcome(RunStatus status, ErrorClass errorClass, String message) {
    }

    /**
     * Derives the outcome from the runtime's end event and the process exit. The end event only counts if the process
     * matches it, otherwise it is classified as a tool error.
     *
     * @param endEvent end event or {@code null}
     * @param exitCode exit code or {@code null} if the process was aborted
     */
    public static Outcome evaluate(RuntimeEvent endEvent, Integer exitCode, boolean timedOut, String protocolViolation) {
        if (timedOut) {
            return new Outcome(RunStatus.FAILED, ErrorClass.ENVIRONMENT, "Zeitlimit überschritten");
        }
        if (protocolViolation != null) {
            return new Outcome(RunStatus.FAILED, ErrorClass.TOOL,
                    "Schnittstelle zur Runtime verletzt: " + protocolViolation);
        }
        if (endEvent == null) {
            String message = exitCode != null && exitCode != 0
                    ? "Testprozess ohne Ergebnis beendet (Exit-Code " + exitCode + ")"
                    : "Testprozess hat kein Ergebnis gemeldet";
            return new Outcome(RunStatus.FAILED, ErrorClass.TOOL, message);
        }
        boolean passed = endEvent.text("status").equals("passed");
        if (passed) {
            if (exitCode != null && exitCode != 0) {
                return new Outcome(RunStatus.FAILED, ErrorClass.TOOL,
                        "Lauf als bestanden gemeldet, Prozess endete mit Exit-Code " + exitCode);
            }
            return new Outcome(RunStatus.PASSED, null, null);
        }
        JsonNode error = endEvent.json().path("error");
        return new Outcome(RunStatus.FAILED, ErrorClass.from(error.path("errorClass").asText()),
                error.path("message").asText(""));
    }
}
