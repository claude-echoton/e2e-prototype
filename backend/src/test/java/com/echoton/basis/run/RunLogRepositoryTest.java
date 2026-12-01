package com.echoton.basis.run;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.ResultSet;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;

@QuarkusTest
class RunLogRepositoryTest {

    @Inject
    RunLogRepository runLog;
    @Inject
    RunRepository runs;
    @Inject
    DataSource dataSource;
    @Inject
    ObjectMapper json;

    private String newRun() {
        String id = UUID.randomUUID().toString();
        runs.create(new Run(id, "antrag-anlegen", "abc", "1.2.3", null, false, RunStatus.WAITING, null, null, Instant.now(),
                null, null));
        return id;
    }

    @Test
    void entriesArePersistedImmediatelyAndOrdered() throws Exception {
        String id = newRun();
        var params = json.readTree("{\"antragId\":\"4711\",\"liste\":[1,2],\"text\":\"Ünï\\\"code\"}");

        runLog.append(id, "antrag", "4711", "undo/antrag.ts", params, Instant.now());
        runLog.append(id, "dokument", "d-1", "undo/dokument.ts", json.createObjectNode(), Instant.now());

        // Read directly from the database, not via the repository: this is how a process reads after a restart.
        try (Connection c = dataSource.getConnection();
                var s = c.prepareStatement("SELECT nr, object_type, object_id, handler, params FROM run_log WHERE run_id = ? ORDER BY nr")) {
            s.setString(1, id);
            try (ResultSet r = s.executeQuery()) {
                assertTrue(r.next());
                assertEquals(1, r.getInt(1));
                assertEquals("antrag", r.getString(2));
                assertEquals("4711", r.getString(3));
                assertEquals("undo/antrag.ts", r.getString(4));
                assertEquals(params, json.readTree(r.getString(5)));
                assertTrue(r.next());
                assertEquals(2, r.getInt(1));
                assertEquals("d-1", r.getString(3));
            }
        }
        List<UndoEntry> readEntries = runLog.load(id);
        assertEquals(2, readEntries.size());
        assertEquals(params, readEntries.get(0).params());
        assertEquals("dokument", readEntries.get(1).objectType());
    }

    @Test
    void entryAppearsAsUndoEventInLiveStream() {
        String id = newRun();

        runLog.append(id, "antrag", "4711", "undo/antrag.ts", json.createObjectNode(), Instant.now());

        List<RunEvent> events = runs.eventsAfter(id, 0);
        assertEquals(1, events.size());
        assertEquals("undo", events.get(0).type());
        assertTrue(events.get(0).data().contains("\"id\":\"4711\""));
    }

    @Test
    void runLogsOfOtherRunsStaySeparate() {
        String a = newRun();
        String b = newRun();
        runLog.append(a, "antrag", "1", "h", json.createObjectNode(), Instant.now());

        assertEquals(1, runLog.load(a).size());
        assertTrue(runLog.load(b).isEmpty());
    }
}
