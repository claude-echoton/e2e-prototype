package com.echoton.basis.run;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The stored event stream of a run (run events, see GLOSSARY.md): validation, limits and persistence on the write
 * side, projections on the read side. The stored JSON ({@link RunEvent#data()}) stays in the interface format
 * (ADR 0001); callers never parse it themselves.
 */
@ApplicationScoped
public class RunEvents {

    static final int MAX_LOG_EVENTS = 1000;
    static final int MAX_RESULTS = 200;

    private static final ObjectMapper JSON = new ObjectMapper();

    /** Origin of an input; it decides which rules apply. */
    public enum Source {
        /** Body of the loopback endpoint: exactly one event, never {@code end}. */
        LOOPBACK,
        /** Line of the reporter: an event, or free scenario output that is stored as log line. */
        STDOUT,
        /** Line of stderr: always free output, stored as log line. */
        STDERR
    }

    public record Step(String name, String status, String time, Long durationMs) {
    }

    public record Result(String kind, String name, String value) {
    }

    public record LogLine(String time, String source, String text) {
    }

    @Inject
    RunRepository repository;
    @Inject
    RunLogRepository runLog;

    private final Map<String, AtomicInteger> logCounter = new ConcurrentHashMap<>();
    private final Map<String, AtomicInteger> resultCounter = new ConcurrentHashMap<>();

    /**
     * Validates one input of the given source and stores it as event of the run.
     *
     * @param input body for {@link Source#LOOPBACK}, otherwise one output line
     * @return the stored event; empty if the input was free output (stored as log line or dropped)
     * @throws InvalidEventException if the input violates the interface or a limit
     */
    public Optional<RuntimeEvent> accept(String runId, Source source, String input) {
        return switch (source) {
            case LOOPBACK -> {
                RuntimeEvent event = EventParser.readStrict(input);
                if (event.type() == EventType.END) {
                    throw new InvalidEventException("Das Ende eines Laufs meldet nur der Reporter über stdout");
                }
                store(runId, event);
                yield Optional.of(event);
            }
            case STDOUT -> {
                Optional<RuntimeEvent> event = EventParser.read(input);
                if (event.isPresent()) {
                    store(runId, event.get());
                    yield event;
                }
                storeFreeLine(runId, source, input);
                yield Optional.empty();
            }
            case STDERR -> {
                storeFreeLine(runId, source, input);
                yield Optional.empty();
            }
        };
    }

    /** Appends a status event of the run (waiting, running, passed, failed). */
    public void appendStatus(String runId, RunStatus status, ErrorClass errorClass, String message) {
        RunRepository.NewEvent event = statusEvent(status, errorClass, message);
        repository.appendEvent(runId, Instant.now(), event.type().value(), event.data());
    }

    static RunRepository.NewEvent statusEvent(RunStatus status, ErrorClass errorClass, String message) {
        ObjectNode node = JSON.createObjectNode();
        node.put("basis", RuntimeEvent.VERSION).put("type", EventType.STATUS.value()).put("status", status.value());
        if (errorClass != null) {
            node.put("errorClass", errorClass.value());
        }
        if (message != null) {
            node.put("errorMessage", message);
        }
        return new RunRepository.NewEvent(EventType.STATUS, node.toString());
    }

    /** Releases the limit counters of a run once it is over. */
    public void release(String runId) {
        logCounter.remove(runId);
        resultCounter.remove(runId);
    }

    /** Raw events after {@code nr}, for the live stream. */
    public List<RunEvent> after(String runId, int nr) {
        return repository.eventsAfter(runId, nr);
    }

    /** Whether the event reports a final status, so that nothing follows for the run. */
    public static boolean isFinalStatus(RunEvent event) {
        return event.is(EventType.STATUS) && RunStatus.from(parse(event).path("status").asText()).finished();
    }

    public record Projection(List<Step> steps, List<Result> results, List<LogLine> logs) {
    }

    /** Steps, results and log lines of a run, derived from a single read of its events. */
    public Projection project(String runId) {
        List<Step> steps = new ArrayList<>();
        List<Result> results = new ArrayList<>();
        List<LogLine> logs = new ArrayList<>();
        for (RunEvent e : after(runId, 0)) {
            if (e.is(EventType.STEP)) {
                steps.add(toStep(e));
            } else if (e.is(EventType.RESULT)) {
                JsonNode k = parse(e);
                results.add(new Result(k.path("kind").asText(), k.path("name").asText(), k.path("value").asText()));
            } else if (e.is(EventType.LOG)) {
                JsonNode k = parse(e);
                logs.add(new LogLine(e.time().toString(), k.path("source").asText("stdout"), k.path("text").asText()));
            }
        }
        return new Projection(steps, results, logs);
    }

    private static Step toStep(RunEvent e) {
        JsonNode k = parse(e);
        return new Step(k.path("name").asText(), k.path("status").asText(), e.time().toString(),
                k.has("durationMs") ? k.get("durationMs").asLong() : null);
    }

    private static JsonNode parse(RunEvent e) {
        try {
            return JSON.readTree(e.data());
        } catch (IOException ex) {
            throw new IllegalStateException("Event not readable: " + ex.getMessage(), ex);
        }
    }

    private void store(String runId, RuntimeEvent event) {
        if (event.type() == EventType.UNDO_RESULT) {
            recordUndoResult(runId, event);
        }
        if (event.type() == EventType.LOG && logLimitReached(runId)) {
            return;
        }
        if (event.type() == EventType.RESULT
                && resultCounter.computeIfAbsent(runId, k -> new AtomicInteger()).incrementAndGet() > MAX_RESULTS) {
            throw new InvalidEventException("Zu viele Ergebnisse (höchstens " + MAX_RESULTS + " je Lauf)");
        }
        repository.appendEvent(runId, Instant.now(), event.type().value(), event.json().toString());
    }

    private void storeFreeLine(String runId, Source source, String line) {
        if (line.isBlank() || logLimitReached(runId)) {
            return;
        }
        ObjectNode log = JSON.createObjectNode();
        log.put("basis", RuntimeEvent.VERSION).put("type", EventType.LOG.value())
                .put("source", source == Source.STDERR ? "stderr" : "stdout").put("text", line);
        repository.appendEvent(runId, Instant.now(), EventType.LOG.value(), log.toString());
    }

    /** Counts a log event of any source; beyond the limit it is discarded silently. */
    private boolean logLimitReached(String runId) {
        return logCounter.computeIfAbsent(runId, k -> new AtomicInteger()).incrementAndGet() > MAX_LOG_EVENTS;
    }

    /** Result goes straight into the run log of the original run, even if the undo run aborts afterwards. */
    private void recordUndoResult(String runId, RuntimeEvent event) {
        Run run = repository.load(runId).orElseThrow(() -> new InvalidEventException("Lauf unbekannt"));
        if (run.mode() != RunMode.UNDO) {
            throw new InvalidEventException("Ein Undo-Ergebnis meldet nur ein Undo-Lauf");
        }
        int nr = event.json().path("nr").asInt();
        UndoStatus status = UndoStatus.from(event.text("status"));
        if (!runLog.recordResult(run.undoOf(), nr, status, event.text("message"), Instant.now())) {
            throw new InvalidEventException("Kein offener Undo-Eintrag mit Nr. " + nr);
        }
    }
}
