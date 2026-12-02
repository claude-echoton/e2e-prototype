package com.echoton.basis.run;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javax.sql.DataSource;

/** Run status and events in SQLite. */
@ApplicationScoped
public class RunRepository {

    private static final String COLUMNS = "id, scenario_id, scenario_version, package_version, name, data_mode, "
            + "status, error_class, error_message, created_at, started_at, finished_at, mode, undo_of";

    @Inject
    DataSource dataSource;

    public void create(Run run) {
        execute("INSERT INTO run (id, scenario_id, scenario_version, package_version, name, data_mode, status, "
                + "created_at, mode, undo_of) VALUES (?,?,?,?,?,?,?,?,?,?)",
                run.id(), run.scenarioId(), run.scenarioVersion(), run.packageVersion(), run.name(),
                run.dataMode() ? 1 : 0, run.status().value(), run.createdAt().toString(), run.mode().value(),
                run.undoOf());
    }

    public List<Run> history(int limit) {
        List<Run> runs = new ArrayList<>();
        try (Connection c = dataSource.getConnection();
                PreparedStatement s = c.prepareStatement(
                        "SELECT " + COLUMNS + " FROM run ORDER BY created_at DESC, rowid DESC LIMIT ?")) {
            s.setInt(1, limit);
            try (ResultSet r = s.executeQuery()) {
                while (r.next()) {
                    runs.add(read(r));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Runs not readable: " + e.getMessage(), e);
        }
        return runs;
    }

    /**
     * IDs of finished runs before {@code cutoff} without open undo entries (resolved and discarded ones do not count).
     */
    public List<String> expiredWithoutRunLog(Instant cutoff) {
        List<String> ids = new ArrayList<>();
        try (Connection c = dataSource.getConnection();
                PreparedStatement s = c.prepareStatement("SELECT id FROM run WHERE finished_at IS NOT NULL "
                        + "AND finished_at < ? AND NOT EXISTS (SELECT 1 FROM run_log u WHERE u.run_id = run.id "
                        + "AND u.status IN ('open', 'failed'))")) {
            s.setString(1, cutoff.toString());
            try (ResultSet r = s.executeQuery()) {
                while (r.next()) {
                    ids.add(r.getString(1));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Runs not readable: " + e.getMessage(), e);
        }
        return ids;
    }

    /**
     * Deletes the run with its events and resolved undo entries, provided it (re-checked under the write lock) has no
     * open undo entry. Returns whether it was deleted.
     */
    public boolean delete(String id) {
        synchronized (SEQUENCE_LOCK) {
            try (Connection c = dataSource.getConnection()) {
                c.setAutoCommit(false);
                try {
                    try (PreparedStatement s = c.prepareStatement(
                            "SELECT 1 FROM run_log WHERE run_id = ? AND status IN ('open', 'failed') LIMIT 1")) {
                        s.setString(1, id);
                        try (ResultSet r = s.executeQuery()) {
                            if (r.next()) {
                                c.rollback();
                                return false;
                            }
                        }
                    }
                    try (PreparedStatement s = c.prepareStatement("DELETE FROM run_log WHERE run_id = ?")) {
                        s.setString(1, id);
                        s.executeUpdate();
                    }
                    try (PreparedStatement s = c.prepareStatement("DELETE FROM run_event WHERE run_id = ?")) {
                        s.setString(1, id);
                        s.executeUpdate();
                    }
                    try (PreparedStatement s = c.prepareStatement("DELETE FROM run WHERE id = ?")) {
                        s.setString(1, id);
                        s.executeUpdate();
                    }
                    c.commit();
                    return true;
                } catch (SQLException | RuntimeException e) {
                    c.rollback();
                    throw e;
                }
            } catch (SQLException e) {
                throw new IllegalStateException("Run not deletable: " + e.getMessage(), e);
            }
        }
    }

    public Optional<Run> load(String id) {
        try (Connection c = dataSource.getConnection();
                PreparedStatement s = c.prepareStatement("SELECT " + COLUMNS + " FROM run WHERE id = ?")) {
            s.setString(1, id);
            try (ResultSet r = s.executeQuery()) {
                return r.next() ? Optional.of(read(r)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Run not readable: " + e.getMessage(), e);
        }
    }

    public List<Run> latestPerScenario() {
        List<Run> runs = new ArrayList<>();
        try (Connection c = dataSource.getConnection();
                PreparedStatement s = c.prepareStatement("SELECT " + COLUMNS + " FROM run l WHERE l.rowid = ("
                        + "SELECT x.rowid FROM run x WHERE x.scenario_id = l.scenario_id AND x.mode = 'run' "
                        + "ORDER BY x.created_at DESC, x.rowid DESC LIMIT 1) AND l.mode = 'run' ORDER BY l.scenario_id");
                ResultSet r = s.executeQuery()) {
            while (r.next()) {
                runs.add(read(r));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Runs not readable: " + e.getMessage(), e);
        }
        return runs;
    }

    public void markRunning(String id, Instant time) {
        execute("UPDATE run SET status = ?, started_at = ? WHERE id = ?", RunStatus.RUNNING.value(),
                time.toString(), id);
    }

    /**
     * Writes the final status of the run and its status event in one transaction. Does nothing and returns
     * {@code false} if the run is already finished. {@link RunOutcomes} decides what is written.
     */
    boolean finish(String id, RunStatus status, ErrorClass errorClass, String message, Instant time) {
        synchronized (SEQUENCE_LOCK) {
            try (Connection c = dataSource.getConnection()) {
                c.setAutoCommit(false);
                try {
                    try (PreparedStatement s = c.prepareStatement("UPDATE run SET status = ?, error_class = ?, "
                            + "error_message = ?, finished_at = ? WHERE id = ? AND status IN (?, ?)")) {
                        s.setString(1, status.value());
                        s.setString(2, errorClass == null ? null : errorClass.value());
                        s.setString(3, message);
                        s.setString(4, time.toString());
                        s.setString(5, id);
                        s.setString(6, RunStatus.WAITING.value());
                        s.setString(7, RunStatus.RUNNING.value());
                        if (s.executeUpdate() == 0) {
                            c.rollback();
                            return false;
                        }
                    }
                    insertEvent(c, id, time, EventType.STATUS.value(),
                            RunEvents.statusData(status, errorClass, message));
                    c.commit();
                    return true;
                } catch (SQLException | RuntimeException e) {
                    c.rollback();
                    throw e;
                }
            } catch (SQLException e) {
                throw new IllegalStateException("Run outcome not storable: " + e.getMessage(), e);
            }
        }
    }

    /** IDs of the waiting and running runs. */
    public List<String> unfinished() {
        List<String> ids = new ArrayList<>();
        try (Connection c = dataSource.getConnection();
                PreparedStatement s = c.prepareStatement("SELECT id FROM run WHERE status IN (?, ?)")) {
            s.setString(1, RunStatus.WAITING.value());
            s.setString(2, RunStatus.RUNNING.value());
            try (ResultSet r = s.executeQuery()) {
                while (r.next()) {
                    ids.add(r.getString(1));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Runs not readable: " + e.getMessage(), e);
        }
        return ids;
    }

    /** Shared monitor for all writers that assign sequence numbers. */
    static final Object SEQUENCE_LOCK = new Object();

    /** Appends an event and returns its sequence number (from 1). */
    public int appendEvent(String runId, Instant time, String type, String data) {
        synchronized (SEQUENCE_LOCK) {
            try (Connection c = dataSource.getConnection()) {
                return insertEvent(c, runId, time, type, data);
            } catch (SQLException e) {
                throw new IllegalStateException("Event not storable: " + e.getMessage(), e);
            }
        }
    }

    /** Without its own monitor: the caller holds {@link #SEQUENCE_LOCK}. */
    static int insertEvent(Connection c, String runId, Instant time, String type, String data)
            throws SQLException {
        int nr;
        try (PreparedStatement s = c.prepareStatement(
                "SELECT COALESCE(MAX(nr), 0) + 1 FROM run_event WHERE run_id = ?")) {
            s.setString(1, runId);
            try (ResultSet r = s.executeQuery()) {
                r.next();
                nr = r.getInt(1);
            }
        }
        try (PreparedStatement s = c.prepareStatement(
                "INSERT INTO run_event (run_id, nr, time, type, data) VALUES (?,?,?,?,?)")) {
            s.setString(1, runId);
            s.setInt(2, nr);
            s.setString(3, time.toString());
            s.setString(4, type);
            s.setString(5, data);
            s.executeUpdate();
        }
        return nr;
    }

    public List<RunEvent> eventsAfter(String runId, int nr) {
        List<RunEvent> list = new ArrayList<>();
        try (Connection c = dataSource.getConnection();
                PreparedStatement s = c.prepareStatement(
                        "SELECT nr, time, type, data FROM run_event WHERE run_id = ? AND nr > ? ORDER BY nr")) {
            s.setString(1, runId);
            s.setInt(2, nr);
            try (ResultSet r = s.executeQuery()) {
                while (r.next()) {
                    list.add(new RunEvent(r.getInt(1), Instant.parse(r.getString(2)), r.getString(3),
                            r.getString(4)));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Events not readable: " + e.getMessage(), e);
        }
        return list;
    }

    private void execute(String sql, Object... parameters) {
        try (Connection c = dataSource.getConnection(); PreparedStatement s = c.prepareStatement(sql)) {
            for (int i = 0; i < parameters.length; i++) {
                s.setObject(i + 1, parameters[i]);
            }
            s.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Database write failed: " + e.getMessage(), e);
        }
    }

    private static Run read(ResultSet r) throws SQLException {
        String errorClass = r.getString("error_class");
        return new Run(
                r.getString("id"),
                r.getString("scenario_id"),
                r.getString("scenario_version"),
                r.getString("package_version"),
                r.getString("name"),
                r.getInt("data_mode") != 0,
                RunStatus.from(r.getString("status")),
                errorClass == null ? null : ErrorClass.from(errorClass),
                r.getString("error_message"),
                Instant.parse(r.getString("created_at")),
                parseInstant(r.getString("started_at")),
                parseInstant(r.getString("finished_at")),
                RunMode.from(r.getString("mode")),
                r.getString("undo_of"));
    }

    private static Instant parseInstant(String value) {
        return value == null ? null : Instant.parse(value);
    }
}
