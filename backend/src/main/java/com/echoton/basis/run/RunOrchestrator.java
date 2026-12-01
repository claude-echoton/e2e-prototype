package com.echoton.basis.run;

import com.echoton.basis.config.Config;
import com.echoton.basis.testpackage.PackageHolder;
import com.echoton.basis.testpackage.Scenario;
import com.echoton.basis.testpackage.TextVersion;
import com.echoton.basis.testpackage.PrerequisiteCheck;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.runtime.ShutdownEvent;
import io.quarkus.runtime.StartupEvent;
import io.quarkus.runtime.LaunchMode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.eclipse.microprofile.config.ConfigProvider;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

/**
 * Executes runs one after another: only one run per instance at a time, further starts wait in order of arrival. Each
 * run is a child process with Playwright Test whose events (ADR 0001) are evaluated here.
 */
@ApplicationScoped
public class RunOrchestrator {

    private static final Logger LOG = Logger.getLogger(RunOrchestrator.class);
    private static final int MAX_LOG_EVENTS = 1000;
    private static final int MAX_RESULTS = 200;
    private static final Set<String> INHERITED_ENV = Set.of("PATH", "HOME", "USER", "LANG", "LC_ALL", "TMPDIR",
            "TZ", "DISPLAY", "HTTP_PROXY", "HTTPS_PROXY", "NO_PROXY", "http_proxy", "https_proxy", "no_proxy");

    @Inject
    RunRepository repository;
    @Inject
    PackageHolder packageHolder;
    @Inject
    Config config;
    @Inject
    ObjectMapper json;
    @Inject
    PrerequisiteCheck prerequisiteCheck;
    @Inject
    RunLogRepository runLog;

    @ConfigProperty(name = "basis.runner.command")
    String runnerCommand;
    @ConfigProperty(name = "basis.data.path")
    String dataPath;
    @ConfigProperty(name = "basis.package.directory")
    String packageDirectory;
    @ConfigProperty(name = "basis.run.timeout-seconds")
    Optional<Integer> timeoutSeconds;
    @ConfigProperty(name = "basis.undo.config", defaultValue = "/opt/basis/runtime/dist/undo.config.js")
    String undoConfig;
    @ConfigProperty(name = "basis.run.grace-seconds", defaultValue = "15")
    int graceSeconds;

    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "run-worker");
        t.setDaemon(true);
        return t;
    });
    private final Map<String, String> tokens = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();
    private final Object lock = new Object();
    /** Waiting and running runs in order of arrival, guarded by {@link #lock}. */
    private final Map<String, QueueEntry> activeRuns = new java.util.LinkedHashMap<>();
    private volatile Process runningProcess;

    private static final class QueueEntry {
        final Run run;
        /** Absent for an undo run: it does not need the scenario, only the run log. */
        final Scenario scenario;
        boolean started;
        volatile boolean aborted;
        Process process;

        QueueEntry(Run run, Scenario scenario) {
            this.run = run;
            this.scenario = scenario;
        }
    }

    /** Current run (if one is running) and the waiting runs in order of their start. */
    public record RunQueue(Run current, List<Run> waiting) {
    }

    public enum AbortOutcome { ABORTED, UNKNOWN }

    void onStart(@Observes StartupEvent event) {
        for (String id : repository.failInterrupted("Backend wurde während des Laufs beendet", Instant.now())) {
            appendStatusEvent(id, RunStatus.FAILED, ErrorClass.TOOL, "Backend wurde während des Laufs beendet");
            LOG.warnf("Interrupted run %s marked as failed", id);
        }
    }

    void onShutdown(@Observes ShutdownEvent event) {
        worker.shutdownNow();
        Process p = runningProcess;
        if (p != null) {
            terminate(p);
        }
    }

    public Run start(Scenario scenario, String name, boolean dataMode) {
        Run run = new Run(UUID.randomUUID().toString(), scenario.id(), scenarioVersion(scenario),
                packageHolder.testPackage().version(), name == null || name.isBlank() ? null : name.strip(), dataMode,
                RunStatus.WAITING, null, null, Instant.now(),
                null, null);
        QueueEntry queueEntry = new QueueEntry(run, scenario);
        synchronized (lock) {
            repository.create(run);
            appendStatusEvent(run.id(), RunStatus.WAITING, null, null);
            activeRuns.put(run.id(), queueEntry);
        }
        worker.execute(() -> execute(queueEntry));
        return run;
    }

    /** Version of a scenario: short hash of its text (the manifest carries none of its own). */
    static String scenarioVersion(Scenario scenario) {
        return TextVersion.shortHash(scenario.text());
    }

    public boolean undoActive(String originalRunId) {
        synchronized (lock) {
            return activeRuns.values().stream().anyMatch(e -> originalRunId.equals(e.run.undoOf()));
        }
    }

    /**
     * Starts the undo run for the run log of a finished run. The run reads the open entries only when it starts, not
     * when it is queued. If an undo for this run is already queued or active, the result is empty.
     */
    public Optional<Run> startUndo(Run original) {
        Run run = new Run(UUID.randomUUID().toString(), original.scenarioId(), null,
                packageHolder.testPackage().version(), null, false, RunStatus.WAITING, null, null, Instant.now(), null, null,
                RunMode.UNDO, original.id());
        QueueEntry queueEntry = new QueueEntry(run, null);
        synchronized (lock) {
            if (activeRuns.values().stream().anyMatch(e -> original.id().equals(e.run.undoOf()))) {
                return Optional.empty();
            }
            repository.create(run);
            appendStatusEvent(run.id(), RunStatus.WAITING, null, null);
            activeRuns.put(run.id(), queueEntry);
        }
        worker.execute(() -> execute(queueEntry));
        return Optional.of(run);
    }

    public RunQueue queue() {
        List<QueueEntry> queueEntries;
        synchronized (lock) {
            queueEntries = new ArrayList<>(activeRuns.values());
        }
        Run current = null;
        List<Run> waiting = new ArrayList<>();
        for (QueueEntry e : queueEntries) {
            Run run = repository.load(e.run.id()).orElse(e.run);
            if (run.status() == RunStatus.RUNNING) {
                current = run;
            } else if (run.status() == RunStatus.WAITING) {
                waiting.add(run);
            }
        }
        return new RunQueue(current, List.copyOf(waiting));
    }

    /**
     * Aborts a waiting or running run. The run ends as failed; this does not trigger an undo.
     * For a running run the child process tree is terminated, the run log so far is kept.
     */
    public AbortOutcome abort(String runId) {
        synchronized (lock) {
            QueueEntry e = activeRuns.get(runId);
            if (e == null) {
                return AbortOutcome.UNKNOWN;
            }
            e.aborted = true;
            if (!e.started) {
                activeRuns.remove(runId);
                finish(runId, ABORT_OUTCOME);
            } else if (e.process != null) {
                terminate(e.process);
            }
            return AbortOutcome.ABORTED;
        }
    }

    /**
     * Accepts an event of the runtime via the loopback endpoint. The caller checks the token with {@link #tokenValid}.
     */
    public void acceptEvent(String runId, RuntimeEvent event) {
        if (event.type().equals("end")) {
            throw new InvalidEventException("Das Ende eines Laufs meldet nur der Reporter über stdout");
        }
        store(runId, event);
    }

    public boolean tokenValid(String runId, String token) {
        String expected = tokens.get(runId);
        return expected != null && token != null && MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                token.getBytes(StandardCharsets.UTF_8));
    }

    private void execute(QueueEntry queueEntry) {
        Run run = queueEntry.run;
        Scenario scenario = queueEntry.scenario;
        String id = run.id();
        synchronized (lock) {
            if (queueEntry.aborted) {
                return;
            }
            queueEntry.started = true;
        }
        String token = newToken();
        tokens.put(id, token);
        Process process = null;
        try {
            repository.markRunning(id, Instant.now());
            appendStatusEvent(id, RunStatus.RUNNING, null, null);
            List<String> missing = scenario == null ? List.of() : prerequisiteCheck.missing(scenario);
            if (!missing.isEmpty()) {
                finish(id, new EventEvaluation.Outcome(RunStatus.FAILED, ErrorClass.ENVIRONMENT,
                        "Voraussetzung nicht erfüllt: " + String.join("; ", missing)));
                return;
            }
            Duration limit = timeLimit(timeoutSeconds, scenario == null ? null : scenario.timeLimitMinutes(),
                    config.scenarioTimeLimitMinutes());
            Path runPath = Path.of(dataPath, "runs", id);
            Files.createDirectories(runPath);
            createSessionsDirectory();
            Path undoRunLog = null;
            if (scenario == null) {
                List<UndoEntry> openEntries = runLog.openEntries(run.undoOf());
                if (openEntries.isEmpty()) {
                    finish(id, new EventEvaluation.Outcome(RunStatus.PASSED, null, null));
                    return;
                }
                undoRunLog = runPath.resolve("undo-run-log.json");
                List<UndoEntry> reversed = new ArrayList<>(openEntries);
                java.util.Collections.reverse(reversed);
                Files.writeString(undoRunLog, json.writeValueAsString(reversed));
            }

            ProcessBuilder pb = new ProcessBuilder(command(scenario, runPath, limit));
            pb.directory(Path.of(packageDirectory).toAbsolutePath().toFile());
            prepareEnvironment(pb.environment(), id, token, runPath, run.dataMode(), scenario);
            if (undoRunLog != null) {
                pb.environment().put("BASIS_UNDO_RUN_LOG", undoRunLog.toAbsolutePath().toString());
            }
            process = pb.start();
            runningProcess = process;
            synchronized (lock) {
                queueEntry.process = process;
                if (queueEntry.aborted) {
                    terminate(process);
                }
            }
            OutputReader outputReader = new OutputReader(id, process);
            outputReader.start();

            boolean done = process.waitFor(limit.toSeconds() + graceSeconds, TimeUnit.SECONDS);
            if (!done) {
                terminate(process);
            }
            outputReader.awaitCompletion();
            Integer exit = done ? process.exitValue() : null;
            finish(id, queueEntry.aborted && outputReader.end == null ? ABORT_OUTCOME
                    : EventEvaluation.evaluate(outputReader.end, exit, !done, outputReader.protocolViolation));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            if (process != null) {
                terminate(process);
            }
            finish(id, queueEntry.aborted ? ABORT_OUTCOME : new EventEvaluation.Outcome(RunStatus.FAILED,
                    ErrorClass.TOOL, "Lauf wurde unterbrochen"));
        } catch (IOException | RuntimeException e) {
            LOG.errorf(e, "Run %s not executable", id);
            finish(id, queueEntry.aborted ? ABORT_OUTCOME : new EventEvaluation.Outcome(RunStatus.FAILED,
                    ErrorClass.TOOL, "Testprozess nicht ausführbar: " + e.getMessage()));
        } finally {
            if (process != null) {
                terminate(process);
            }
            runningProcess = null;
            synchronized (lock) {
                activeRuns.remove(id);
            }
            tokens.remove(id);
            logCounter.remove(id);
            resultCounter.remove(id);
        }
    }

    /** Order: technical override (tests), time limit of the scenario from the manifest, default of the instance. */
    static Duration timeLimit(Optional<Integer> overrideSeconds, Integer scenarioMinutes, int defaultMinutes) {
        return overrideSeconds.map(Duration::ofSeconds)
                .orElseGet(() -> Duration.ofMinutes(scenarioMinutes != null ? scenarioMinutes : defaultMinutes));
    }

    /** Only the container user may read the stored sessions of the personas. */
    private void createSessionsDirectory() throws IOException {
        Path sessions = Path.of(dataPath, "sessions");
        Files.createDirectories(sessions);
        try {
            Files.setPosixFilePermissions(sessions, PosixFilePermissions.fromString("rwx------"));
        } catch (UnsupportedOperationException e) {
            LOG.warnf("Cannot set file permissions for %s", sessions);
        }
    }

    private List<String> command(Scenario scenario, Path runPath, Duration limit) {
        List<String> command = new ArrayList<>(List.of(runnerCommand.strip().split("\\s+")));
        command.add("--workers=1");
        command.add("--timeout=" + limit.toMillis());
        command.add("--output=" + runPath.toAbsolutePath().resolve("output"));
        if (scenario == null) {
            // The undo run is a spec of the runtime, not of the package: so it uses its own config instead of a file filter
            command.removeIf(arg -> arg.startsWith("--config="));
            command.add("--config=" + undoConfig);
            return command;
        }
        // Playwright filters positional arguments as a regex on the file path, so anchor exactly
        command.add("/" + scenario.spec().replaceAll("[.*+?^${}()|\\[\\]\\\\]", "\\\\$0") + "$");
        return command;
    }

    private void prepareEnvironment(Map<String, String> env, String runId, String token, Path runPath, boolean dataMode,
            Scenario scenario) throws IOException {
        Map<String, String> own = System.getenv();
        env.clear();
        own.forEach((k, v) -> {
            if (INHERITED_ENV.contains(k) || k.startsWith("PLAYWRIGHT_") || k.startsWith("NODE_")) {
                env.put(k, v);
            }
        });
        List<Map<String, String>> personas = config.personas().stream()
                .map(p -> Map.of("name", p.name(), "role", p.role(), "username", p.username(),
                        "password", p.password()))
                .toList();
        env.put("BASIS_RUN_ID", runId);
        env.put("BASIS_RUN_TOKEN", token);
        env.put("BASIS_LOOPBACK_URL", "http://127.0.0.1:" + httpPort());
        env.put("BASIS_RUN_PATH", runPath.toAbsolutePath().toString());
        env.put("BASIS_PACKAGE_PATH", Path.of(packageDirectory).toAbsolutePath().toString());
        env.put("BASIS_SESSIONS_PATH", Path.of(dataPath, "sessions").toAbsolutePath().toString());
        env.put("BASIS_ARTIFACTS", config.recordArtifacts() ? "on" : "off");
        env.put("BASIS_APP_URL", config.appUrl().toString());
        env.put("BASIS_IDP_URL", config.idpUrl().toString());
        env.put("BASIS_PERSONAS", json.writeValueAsString(personas));
        if (scenario != null) {
            // An undo run has no scenario and therefore no declaration: the runtime then skips the declaration check
            env.put("BASIS_PERSONAS_DECLARED", json.writeValueAsString(scenario.prerequisites().personas()));
        }
        if (dataMode) {
            env.put("BASIS_DATA_MODE", "1");
        }
    }

    static int httpPort() {
        String name = LaunchMode.current() == LaunchMode.TEST ? "quarkus.http.test-port" : "quarkus.http.port";
        return ConfigProvider.getConfig().getValue(name, Integer.class);
    }

    private String newToken() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static final EventEvaluation.Outcome ABORT_OUTCOME = new EventEvaluation.Outcome(
            RunStatus.FAILED, ErrorClass.ABORT, "Vom Nutzer abgebrochen");

    private static void terminate(Process p) {
        p.descendants().forEach(ProcessHandle::destroyForcibly);
        p.destroyForcibly();
    }

    private void finish(String id, EventEvaluation.Outcome outcome) {
        repository.finish(id, outcome.status(), outcome.errorClass(), outcome.message(), Instant.now());
        appendStatusEvent(id, outcome.status(), outcome.errorClass(), outcome.message());
    }

    private void appendStatusEvent(String id, RunStatus status, ErrorClass errorClass, String message) {
        ObjectNode node = json.createObjectNode();
        node.put("basis", RuntimeEvent.VERSION).put("type", "status").put("status", status.value());
        if (errorClass != null) {
            node.put("errorClass", errorClass.value());
        }
        if (message != null) {
            node.put("errorMessage", message);
        }
        repository.appendEvent(id, Instant.now(), "status", node.toString());
    }

    private final Map<String, AtomicInteger> resultCounter = new ConcurrentHashMap<>();
    private final Map<String, AtomicInteger> logCounter = new ConcurrentHashMap<>();

    private void store(String id, RuntimeEvent event) {
        if (event.type().equals("undo-result")) {
            recordUndoResult(id, event);
        }
        if (event.type().equals("log")
                && logCounter.computeIfAbsent(id, k -> new AtomicInteger()).incrementAndGet() > MAX_LOG_EVENTS) {
            return;
        }
        if (event.type().equals("result")
                && resultCounter.computeIfAbsent(id, k -> new AtomicInteger()).incrementAndGet() > MAX_RESULTS) {
            throw new InvalidEventException("Zu viele Ergebnisse (höchstens " + MAX_RESULTS + " je Lauf)");
        }
        repository.appendEvent(id, Instant.now(), event.type(), event.json().toString());
    }

    /** Result goes straight into the run log of the original run, even if the undo run aborts afterwards. */
    private void recordUndoResult(String id, RuntimeEvent event) {
        Run run = repository.load(id).orElseThrow(() -> new InvalidEventException("Lauf unbekannt"));
        if (run.mode() != RunMode.UNDO) {
            throw new InvalidEventException("Ein Undo-Ergebnis meldet nur ein Undo-Lauf");
        }
        int nr = event.json().path("nr").asInt();
        UndoStatus status = UndoStatus.from(event.text("status"));
        if (!runLog.recordResult(run.undoOf(), nr, status, event.text("message"), Instant.now())) {
            throw new InvalidEventException("Kein offener Undo-Eintrag mit Nr. " + nr);
        }
    }

    /** Reads stdout (events) and stderr (log lines) of the child process. */
    private final class OutputReader {
        private final String id;
        private final Process process;
        private final AtomicInteger logs = new AtomicInteger();
        private Thread out;
        private Thread err;
        volatile RuntimeEvent end;
        volatile String protocolViolation;

        OutputReader(String id, Process process) {
            this.id = id;
            this.process = process;
        }

        void start() {
            out = new Thread(() -> readStream(process.getInputStream(), "stdout"), "run-stdout");
            err = new Thread(() -> readStream(process.getErrorStream(), "stderr"), "run-stderr");
            out.start();
            err.start();
        }

        void awaitCompletion() throws InterruptedException {
            out.join(5000);
            err.join(5000);
        }

        private void readStream(java.io.InputStream stream, String source) {
            try (BufferedReader r = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) {
                    handleLine(line, source);
                }
            } catch (IOException e) {
                LOG.debugf("Output of run %s ended: %s", id, e.getMessage());
            }
        }

        private void handleLine(String line, String source) {
            try {
                Optional<RuntimeEvent> event = source.equals("stdout") ? EventEvaluation.read(line)
                        : Optional.empty();
                if (event.isPresent()) {
                    if (event.get().type().equals("end")) {
                        end = event.get();
                    }
                    store(id, event.get());
                } else if (!line.isBlank() && logs.incrementAndGet() <= MAX_LOG_EVENTS) {
                    ObjectNode log = json.createObjectNode();
                    log.put("basis", RuntimeEvent.VERSION).put("type", "log").put("source", source).put("text", line);
                    repository.appendEvent(id, Instant.now(), "log", log.toString());
                }
            } catch (InvalidEventException e) {
                if (protocolViolation == null) {
                    protocolViolation = e.getMessage();
                }
            }
        }
    }
}
