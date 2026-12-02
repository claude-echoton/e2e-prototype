package com.echoton.basis.run;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.echoton.basis.config.Config;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.junit.jupiter.api.Test;

@QuarkusTest
class RetentionTest {

    @Inject
    Retention retention;
    @Inject
    RunRepository runs;
    @Inject
    RunLogRepository runLog;
    @Inject
    Config config;
    @Inject
    ObjectMapper json;

    @ConfigProperty(name = "basis.data.path")
    String dataPath;

    private String finishedRun(Duration age, RunStatus status) throws Exception {
        String id = UUID.randomUUID().toString();
        Instant end = Instant.now().minus(age);
        runs.create(new Run(id, "antrag-anlegen", "abc", "1.2.3", null, false, RunStatus.WAITING, null, null,
                end.minusSeconds(5), null, null));
        runs.appendEvent(id, end, "status", "{}");
        if (status.finished()) {
            runs.finish(id, new RunOutcomes.Outcome(status, null, null),
                    RunEvents.statusEvent(status, null, null), end);
        }
        Path dir = Path.of(dataPath, "runs", id);
        Files.createDirectories(dir.resolve("trace"));
        Files.writeString(dir.resolve("trace/report.txt"), "x");
        return id;
    }

    private Path runDir(String id) {
        return Path.of(dataPath, "runs", id);
    }

    @Test
    void retentionComesFromConfiguration() {
        assertEquals(14, config.retentionDays());
    }

    @Test
    void oldRunAndItsFilesAreDeleted() throws Exception {
        String old = finishedRun(Duration.ofDays(15), RunStatus.PASSED);

        assertTrue(retention.cleanUp(Instant.now()) >= 1);

        assertTrue(runs.load(old).isEmpty());
        assertTrue(runs.eventsAfter(old, 0).isEmpty());
        assertFalse(Files.exists(runDir(old)));
    }

    @Test
    void youngerRunStays() throws Exception {
        String fresh = finishedRun(Duration.ofDays(13), RunStatus.FAILED);

        retention.cleanUp(Instant.now());

        assertTrue(runs.load(fresh).isPresent());
        assertTrue(Files.exists(runDir(fresh)));
    }

    @Test
    void unfinishedRunIsNeverDeleted() throws Exception {
        String running = finishedRun(Duration.ofDays(60), RunStatus.RUNNING);

        retention.cleanUp(Instant.now());

        assertTrue(runs.load(running).isPresent());
        assertTrue(Files.exists(runDir(running)));
    }

    @Test
    void runWithUndoEntriesIsKept() throws Exception {
        String open = finishedRun(Duration.ofDays(90), RunStatus.PASSED);
        runLog.append(open, "antrag", "4711", "undo/antrag.ts", json.createObjectNode(), Instant.now());

        retention.cleanUp(Instant.now());

        assertTrue(runs.load(open).isPresent());
        assertEquals(1, runLog.load(open).size());
        assertTrue(Files.exists(runDir(open)));
    }

    @Test
    void runWithResolvedOrDiscardedRunLogIsDeletedAfterExpiry() throws Exception {
        String resolved = finishedRun(Duration.ofDays(90), RunStatus.PASSED);
        runLog.append(resolved, "antrag", "1", "h", json.createObjectNode(), Instant.now());
        runLog.recordResult(resolved, 1, UndoStatus.SKIPPED, "Zustand weicht ab", Instant.now());
        String discarded = finishedRun(Duration.ofDays(90), RunStatus.FAILED);
        runLog.append(discarded, "antrag", "2", "h", json.createObjectNode(), Instant.now());
        runLog.discard(discarded, Instant.now());
        String failed = finishedRun(Duration.ofDays(90), RunStatus.PASSED);
        runLog.append(failed, "antrag", "3", "h", json.createObjectNode(), Instant.now());
        runLog.recordResult(failed, 1, UndoStatus.FAILED, "kaputt", Instant.now());

        retention.cleanUp(Instant.now());

        assertTrue(runs.load(resolved).isEmpty());
        assertTrue(runLog.load(resolved).isEmpty());
        assertTrue(runs.load(discarded).isEmpty());
        // A failed counter-step is still open and stays
        assertTrue(runs.load(failed).isPresent());
        assertEquals(1, runLog.load(failed).size());
    }

    @Test
    void deletingRechecksUndoEntries() throws Exception {
        String id = finishedRun(Duration.ofDays(90), RunStatus.PASSED);
        runLog.append(id, "antrag", "1", "h", json.createObjectNode(), Instant.now());

        assertFalse(runs.delete(id));
        assertTrue(runs.load(id).isPresent());
    }

    @Test
    void missingFileDirectoryIsNoError() throws Exception {
        String id = finishedRun(Duration.ofDays(20), RunStatus.PASSED);
        Files.delete(runDir(id).resolve("trace/report.txt"));
        Files.delete(runDir(id).resolve("trace"));
        Files.delete(runDir(id));

        retention.cleanUp(Instant.now());

        assertTrue(runs.load(id).isEmpty());
    }
}
