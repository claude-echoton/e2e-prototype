package com.echoton.basis.run;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/** Reads events of the runtime and derives status and error class of a run from them. */
public final class EventEvaluation {

    public static final Set<String> TYPES = Set.of("start", "step", "log", "result", "end", "undo-result");
    private static final Set<String> UNDO_RESULTS = Set.of("reverted", "skipped", "failed");

    private static final Set<String> RESULT_KINDS = Set.of("id", "login", "link");
    private static final int MAX_RESULT_TEXT = 500;
    private static final Pattern HTTP_LINK = Pattern.compile("^https?://", Pattern.CASE_INSENSITIVE);

    private static final ObjectMapper JSON = new ObjectMapper();

    private EventEvaluation() {
    }

    public record Outcome(RunStatus status, ErrorClass errorClass, String message) {
    }

    /**
     * Reads one line of the child process. Lines that are not interface events (free scenario output) yield
     * {@code empty}. An event with an unknown version or type throws {@link InvalidEventException}.
     */
    public static Optional<RuntimeEvent> read(String line) {
        String text = line.strip();
        if (!text.startsWith("{")) {
            return Optional.empty();
        }
        JsonNode json;
        try {
            json = JSON.readTree(text);
        } catch (JsonProcessingException e) {
            return Optional.empty();
        }
        if (json == null || !json.isObject() || !json.has("basis")) {
            return Optional.empty();
        }
        return Optional.of(validate(json));
    }

    /** Like {@link #read}, but for bodies of the loopback endpoint: anything except a valid event is an error. */
    public static RuntimeEvent readStrict(String body) {
        try {
            JsonNode json = JSON.readTree(body);
            if (json == null || !json.isObject()) {
                throw new InvalidEventException("Ereignis muss ein JSON-Objekt sein");
            }
            return validate(json);
        } catch (JsonProcessingException e) {
            throw new InvalidEventException("Ereignis ist kein gültiges JSON");
        }
    }

    private static RuntimeEvent validate(JsonNode json) {
        if (!json.path("basis").isInt() || json.path("basis").asInt() != RuntimeEvent.VERSION) {
            throw new InvalidEventException("Ereignis-Version nicht unterstützt: " + json.path("basis")
                    + " (erwartet " + RuntimeEvent.VERSION + ")");
        }
        String type = json.path("type").asText("");
        if (!TYPES.contains(type)) {
            throw new InvalidEventException("Unbekannter Ereignistyp: '" + type + "'");
        }
        if (type.equals("step") && (json.path("name").asText("").isBlank() || json.path("status").asText("").isBlank())) {
            throw new InvalidEventException("Schritt-Ereignis braucht 'name' und 'status'");
        }
        if (type.equals("undo-result")
                && (!json.path("nr").isInt() || !UNDO_RESULTS.contains(json.path("status").asText("")))) {
            throw new InvalidEventException("Undo-Ergebnis braucht 'nr' und Status reverted, skipped oder failed");
        }
        if (type.equals("result")) {
            validateResult(json);
        }
        if (type.equals("end")) {
            String status = json.path("status").asText("");
            if (!status.equals("passed") && !status.equals("failed")) {
                throw new InvalidEventException("Ende-Ereignis braucht Status 'passed' oder 'failed'");
            }
            if (status.equals("failed")) {
                try {
                    ErrorClass.from(json.path("error").path("errorClass").asText(""));
                } catch (IllegalArgumentException e) {
                    throw new InvalidEventException("Ende-Ereignis braucht error.errorClass (assertion, environment, tool)");
                }
            }
        }
        return new RuntimeEvent(json.get("type").asText(), json);
    }

    private static void validateResult(JsonNode json) {
        if (!RESULT_KINDS.contains(json.path("kind").asText(""))) {
            throw new InvalidEventException("Ergebnis-Ereignis braucht 'kind' (id, login, link)");
        }
        for (String field : List.of("name", "value")) {
            if (!json.path(field).isTextual() || json.path(field).asText().isBlank()) {
                throw new InvalidEventException("Ergebnis-Ereignis braucht '" + field + "' als nicht leeren Text");
            }
        }
        for (String field : List.of("name", "value")) {
            if (json.path(field).asText().length() > MAX_RESULT_TEXT) {
                throw new InvalidEventException("Ergebnis-Ereignis: '" + field + "' ist länger als " + MAX_RESULT_TEXT
                        + " Zeichen");
            }
        }
        if (json.path("kind").asText().equals("link") && !HTTP_LINK.matcher(json.path("value").asText()).find()) {
            throw new InvalidEventException("Ergebnis-Ereignis: ein Link muss mit http:// oder https:// beginnen");
        }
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
