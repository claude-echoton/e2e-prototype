package com.echoton.basis.run;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;

/** Writing of the outcome against the real database. */
@QuarkusTest
class RunOutcomesCommitTest {

    @Inject
    RunOutcomes outcomes;
    @Inject
    RunRepository runs;
    @Inject
    RunEvents events;
    @Inject
    DataSource dataSource;

    private String newRun() {
        String id = UUID.randomUUID().toString();
        runs.create(new Run(id, "antrag-anlegen", "abc", "1.2.3", null, false, RunStatus.WAITING, null, null,
                Instant.now(), null, null));
        return id;
    }

    private List<RunEvent> finalStatuses(String id) {
        return events.after(id, 0).stream().filter(RunEvents::isFinalStatus).toList();
    }

    private void sql(String statement) throws SQLException {
        try (Connection c = dataSource.getConnection(); Statement s = c.createStatement()) {
            s.execute(statement);
        }
    }

    @Test
    void rowAndStatusEventCarryTheSameOutcome() {
        String id = newRun();

        outcomes.conclude(id, new RunOutcomes.Cause.MissingPrerequisites(List.of("Persona fehlt")), false);

        Run run = runs.load(id).orElseThrow();
        assertEquals(RunStatus.FAILED, run.status());
        assertEquals(ErrorClass.ENVIRONMENT, run.errorClass());
        assertEquals("Voraussetzung nicht erfüllt: Persona fehlt", run.errorMessage());
        assertNotNull(run.finishedAt());
        assertEquals(1, finalStatuses(id).size());
        assertEquals("{\"basis\":1,\"type\":\"status\",\"status\":\"failed\",\"errorClass\":\"environment\","
                + "\"errorMessage\":\"Voraussetzung nicht erfüllt: Persona fehlt\"}", finalStatuses(id).get(0).data());
    }

    @Test
    void rowStaysUnfinishedIfTheStatusEventCannotBeStored() throws SQLException {
        String id = newRun();
        sql("CREATE TRIGGER reject_event BEFORE INSERT ON run_event WHEN NEW.run_id = '" + id
                + "' BEGIN SELECT RAISE(ABORT, 'rejected'); END");
        try {
            assertThrows(IllegalStateException.class,
                    () -> outcomes.conclude(id, new RunOutcomes.Cause.NothingToUndo(), false));
        } finally {
            sql("DROP TRIGGER reject_event");
        }

        Run run = runs.load(id).orElseThrow();
        assertEquals(RunStatus.WAITING, run.status());
        assertNull(run.finishedAt());
    }

    @Test
    void firstOutcomeWins() {
        String id = newRun();
        outcomes.conclude(id, new RunOutcomes.Cause.AbortedWhileWaiting(), true);
        Run first = runs.load(id).orElseThrow();

        outcomes.conclude(id, new RunOutcomes.Cause.NothingToUndo(), false);

        assertEquals(first, runs.load(id).orElseThrow());
        assertEquals(1, finalStatuses(id).size());
    }

    @Test
    void restartFailsUnfinishedRunsAndKeepsFinishedOnes() {
        String waiting = newRun();
        String running = newRun();
        runs.markRunning(running, Instant.now());
        events.accept(running, RunEvents.Source.STDOUT, "{\"basis\":1,\"type\":\"end\",\"status\":\"passed\"}");
        String finished = newRun();
        outcomes.conclude(finished, new RunOutcomes.Cause.NothingToUndo(), false);

        List<String> failed = outcomes.concludeAfterRestart();

        assertEquals(List.of(), List.of(waiting, running).stream().filter(id -> !failed.contains(id)).toList());
        for (String id : List.of(waiting, running)) {
            Run run = runs.load(id).orElseThrow();
            assertEquals(RunStatus.FAILED, run.status());
            assertEquals(ErrorClass.TOOL, run.errorClass());
            assertEquals("Backend wurde während des Laufs beendet", run.errorMessage());
            assertEquals(1, finalStatuses(id).size());
        }
        assertEquals(RunStatus.PASSED, runs.load(finished).orElseThrow().status());
        assertEquals(1, finalStatuses(finished).size());
    }
}
