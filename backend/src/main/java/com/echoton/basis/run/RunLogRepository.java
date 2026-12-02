package com.echoton.basis.run;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;

/** Run log (table run_log) in SQLite (ADR 0002). */
@ApplicationScoped
public class RunLogRepository {

    @Inject
    DataSource dataSource;
    @Inject
    ObjectMapper json;

    /** Writes entry and event "undo" in one transaction and returns only after the commit. */
    public UndoEntry append(String runId, String type, String objectId, String handler, JsonNode params,
            Instant time) {
        synchronized (RunRepository.SEQUENCE_LOCK) {
            try (Connection c = dataSource.getConnection()) {
                c.setAutoCommit(false);
                try {
                    int nr;
                    try (PreparedStatement s = c.prepareStatement(
                            "SELECT COALESCE(MAX(nr), 0) + 1 FROM run_log WHERE run_id = ?")) {
                        s.setString(1, runId);
                        try (ResultSet r = s.executeQuery()) {
                            r.next();
                            nr = r.getInt(1);
                        }
                    }
                    UndoEntry entry = new UndoEntry(nr, time, type, objectId, handler, params);
                    try (PreparedStatement s = c.prepareStatement("INSERT INTO run_log "
                            + "(run_id, nr, time, object_type, object_id, handler, params) VALUES (?,?,?,?,?,?,?)")) {
                        s.setString(1, runId);
                        s.setInt(2, nr);
                        s.setString(3, time.toString());
                        s.setString(4, type);
                        s.setString(5, objectId);
                        s.setString(6, handler);
                        s.setString(7, params.toString());
                        s.executeUpdate();
                    }
                    RunRepository.insertEvent(c, runId, time, EventType.UNDO.value(), event(entry).toString());
                    c.commit();
                    return entry;
                } catch (SQLException | RuntimeException e) {
                    c.rollback();
                    throw e;
                }
            } catch (SQLException e) {
                throw new IllegalStateException("Undo entry not storable: " + e.getMessage(), e);
            }
        }
    }

    public List<UndoEntry> load(String runId) {
        List<UndoEntry> list = new ArrayList<>();
        try (Connection c = dataSource.getConnection();
                PreparedStatement s = c.prepareStatement("SELECT nr, time, object_type, object_id, handler, params, status, "
                        + "message FROM run_log WHERE run_id = ? ORDER BY nr")) {
            s.setString(1, runId);
            try (ResultSet r = s.executeQuery()) {
                while (r.next()) {
                    list.add(new UndoEntry(r.getInt(1), Instant.parse(r.getString(2)), r.getString(3),
                            r.getString(4), r.getString(5), json.readTree(r.getString(6)),
                            UndoStatus.from(r.getString(7)), r.getString(8)));
                }
            }
        } catch (SQLException | JsonProcessingException e) {
            throw new IllegalStateException("Run log not readable: " + e.getMessage(), e);
        }
        return list;
    }

    /** Entries not yet reverted or whose revert failed, in order of registration. */
    public List<UndoEntry> openEntries(String runId) {
        return load(runId).stream().filter(e -> e.status().open()).toList();
    }

    /** Number of open entries per finished run. */
    public Map<String, Integer> openCountPerRun() {
        Map<String, Integer> count = new LinkedHashMap<>();
        try (Connection c = dataSource.getConnection();
                PreparedStatement s = c.prepareStatement("SELECT u.run_id, COUNT(*) FROM run_log u "
                        + "JOIN run l ON l.id = u.run_id WHERE l.finished_at IS NOT NULL AND u.status IN ('open', 'failed') "
                        + "GROUP BY u.run_id ORDER BY MAX(l.created_at) DESC, u.run_id");
                ResultSet r = s.executeQuery()) {
            while (r.next()) {
                count.put(r.getString(1), r.getInt(2));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Run log not readable: " + e.getMessage(), e);
        }
        return count;
    }

    /** A handler referenced by open entries, with the number of entries and affected runs. */
    public record OpenHandler(String handler, int entries, int runs) {
    }

    /** All handlers referenced by open or failed entries (of finished and running runs). */
    public List<OpenHandler> openHandlers() {
        List<OpenHandler> list = new ArrayList<>();
        try (Connection c = dataSource.getConnection();
                PreparedStatement s = c.prepareStatement("SELECT handler, COUNT(*), COUNT(DISTINCT run_id) FROM run_log "
                        + "WHERE status IN ('open', 'failed') GROUP BY handler ORDER BY handler");
                ResultSet r = s.executeQuery()) {
            while (r.next()) {
                list.add(new OpenHandler(r.getString(1), r.getInt(2), r.getInt(3)));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Run log not readable: " + e.getMessage(), e);
        }
        return list;
    }

    /** Returns {@code false} if the entry is missing or not open. */
    public boolean recordResult(String runId, int nr, UndoStatus status, String message, Instant time) {
        return update("UPDATE run_log SET status = ?, message = ?, resolved_at = ? "
                + "WHERE run_id = ? AND nr = ? AND status IN ('open', 'failed')", status.value(), message,
                time.toString(), runId, nr) > 0;
    }

    /** Deliberately discards all open entries of a run. Returns the number of discarded entries. */
    public int discard(String runId, Instant time) {
        return update("UPDATE run_log SET status = ?, resolved_at = ? "
                + "WHERE run_id = ? AND status IN ('open', 'failed')", UndoStatus.DISCARDED.value(),
                time.toString(), runId);
    }

    private int update(String sql, Object... parameters) {
        synchronized (RunRepository.SEQUENCE_LOCK) {
            try (Connection c = dataSource.getConnection(); PreparedStatement s = c.prepareStatement(sql)) {
                for (int i = 0; i < parameters.length; i++) {
                    s.setObject(i + 1, parameters[i]);
                }
                return s.executeUpdate();
            } catch (SQLException e) {
                throw new IllegalStateException("Run log not writable: " + e.getMessage(), e);
            }
        }
    }

    private ObjectNode event(UndoEntry e) {
        ObjectNode node = json.createObjectNode();
        node.put("basis", RuntimeEvent.VERSION).put("type", EventType.UNDO.value()).put("nr", e.nr());
        node.put("objectType", e.objectType()).put("id", e.id()).put("handler", e.handler());
        node.set("params", e.params());
        return node;
    }
}
