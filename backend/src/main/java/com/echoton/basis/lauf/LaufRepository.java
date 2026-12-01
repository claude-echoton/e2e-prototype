package com.echoton.basis.lauf;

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

/** Lauf-Status und Ereignisse in SQLite. */
@ApplicationScoped
public class LaufRepository {

    private static final String SPALTEN = "id, scenario_id, scenario_version, package_version, name, data_mode, "
            + "status, error_class, error_message, created_at, started_at, finished_at, mode, undo_of";

    @Inject
    DataSource dataSource;

    public void anlegen(Lauf lauf) {
        ausfuehren("INSERT INTO run (id, scenario_id, scenario_version, package_version, name, data_mode, status, "
                + "created_at, mode, undo_of) VALUES (?,?,?,?,?,?,?,?,?,?)",
                lauf.id(), lauf.scenarioId(), lauf.scenarioVersion(), lauf.packageVersion(), lauf.name(),
                lauf.dataMode() ? 1 : 0, lauf.status().wert(), lauf.createdAt().toString(), lauf.mode().wert(),
                lauf.undoOf());
    }

    public List<Lauf> historie(int limit) {
        List<Lauf> laeufe = new ArrayList<>();
        try (Connection c = dataSource.getConnection();
                PreparedStatement s = c.prepareStatement(
                        "SELECT " + SPALTEN + " FROM run ORDER BY created_at DESC, rowid DESC LIMIT ?")) {
            s.setInt(1, limit);
            try (ResultSet r = s.executeQuery()) {
                while (r.next()) {
                    laeufe.add(lesen(r));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Läufe nicht lesbar: " + e.getMessage(), e);
        }
        return laeufe;
    }

    /** IDs beendeter Läufe vor {@code grenze} ohne offene Undo-Einträge (erledigte und verworfene zählen nicht). */
    public List<String> abgelaufeneOhneProtokoll(Instant grenze) {
        List<String> ids = new ArrayList<>();
        try (Connection c = dataSource.getConnection();
                PreparedStatement s = c.prepareStatement("SELECT id FROM run WHERE finished_at IS NOT NULL "
                        + "AND finished_at < ? AND NOT EXISTS (SELECT 1 FROM run_log u WHERE u.run_id = run.id "
                        + "AND u.status IN ('open', 'failed'))")) {
            s.setString(1, grenze.toString());
            try (ResultSet r = s.executeQuery()) {
                while (r.next()) {
                    ids.add(r.getString(1));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Läufe nicht lesbar: " + e.getMessage(), e);
        }
        return ids;
    }

    /**
     * Löscht den Lauf mit seinen Ereignissen und erledigten Undo-Einträgen, sofern er (unter dem Schreib-Lock erneut
     * geprüft) keinen offenen Undo-Eintrag hat. Liefert, ob er gelöscht wurde.
     */
    public boolean loeschen(String id) {
        synchronized (NUMMERN_LOCK) {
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
                throw new IllegalStateException("Lauf nicht löschbar: " + e.getMessage(), e);
            }
        }
    }

    public Optional<Lauf> laden(String id) {
        try (Connection c = dataSource.getConnection();
                PreparedStatement s = c.prepareStatement("SELECT " + SPALTEN + " FROM run WHERE id = ?")) {
            s.setString(1, id);
            try (ResultSet r = s.executeQuery()) {
                return r.next() ? Optional.of(lesen(r)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Lauf nicht lesbar: " + e.getMessage(), e);
        }
    }

    public List<Lauf> letzteJeSzenario() {
        List<Lauf> laeufe = new ArrayList<>();
        try (Connection c = dataSource.getConnection();
                PreparedStatement s = c.prepareStatement("SELECT " + SPALTEN + " FROM run l WHERE l.rowid = ("
                        + "SELECT x.rowid FROM run x WHERE x.scenario_id = l.scenario_id AND x.mode = 'run' "
                        + "ORDER BY x.created_at DESC, x.rowid DESC LIMIT 1) AND l.mode = 'run' ORDER BY l.scenario_id");
                ResultSet r = s.executeQuery()) {
            while (r.next()) {
                laeufe.add(lesen(r));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Läufe nicht lesbar: " + e.getMessage(), e);
        }
        return laeufe;
    }

    public void alsLaufendMarkieren(String id, Instant zeit) {
        ausfuehren("UPDATE run SET status = ?, started_at = ? WHERE id = ?", LaufStatus.LAEUFT.wert(),
                zeit.toString(), id);
    }

    public void abschliessen(String id, LaufStatus status, Fehlerklasse klasse, String meldung, Instant zeit) {
        ausfuehren("UPDATE run SET status = ?, error_class = ?, error_message = ?, finished_at = ? WHERE id = ?",
                status.wert(), klasse == null ? null : klasse.wert(), meldung, zeit.toString(), id);
    }

    /** Läufe, die ein Neustart oder Absturz unterbrochen hat, gelten als fehlgeschlagen. Liefert ihre IDs. */
    public List<String> unterbrocheneAbschliessen(String meldung, Instant zeit) {
        List<String> ids = new ArrayList<>();
        try (Connection c = dataSource.getConnection();
                PreparedStatement s = c.prepareStatement("SELECT id FROM run WHERE status IN (?, ?)")) {
            s.setString(1, LaufStatus.WARTEND.wert());
            s.setString(2, LaufStatus.LAEUFT.wert());
            try (ResultSet r = s.executeQuery()) {
                while (r.next()) {
                    ids.add(r.getString(1));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Läufe nicht lesbar: " + e.getMessage(), e);
        }
        for (String id : ids) {
            abschliessen(id, LaufStatus.FEHLGESCHLAGEN, Fehlerklasse.TOOL, meldung, zeit);
        }
        return ids;
    }

    /** Gemeinsamer Monitor für alle Schreiber, die laufende Nummern vergeben. */
    static final Object NUMMERN_LOCK = new Object();

    /** Hängt ein Ereignis an und liefert dessen laufende Nummer (ab 1). */
    public int ereignisAnhaengen(String laufId, Instant zeit, String typ, String daten) {
        synchronized (NUMMERN_LOCK) {
            try (Connection c = dataSource.getConnection()) {
                return ereignisEinfuegen(c, laufId, zeit, typ, daten);
            } catch (SQLException e) {
                throw new IllegalStateException("Ereignis nicht speicherbar: " + e.getMessage(), e);
            }
        }
    }

    /** Ohne eigenen Monitor: Der Aufrufer hält {@link #NUMMERN_LOCK}. */
    static int ereignisEinfuegen(Connection c, String laufId, Instant zeit, String typ, String daten)
            throws SQLException {
        int nr;
        try (PreparedStatement s = c.prepareStatement(
                "SELECT COALESCE(MAX(nr), 0) + 1 FROM run_event WHERE run_id = ?")) {
            s.setString(1, laufId);
            try (ResultSet r = s.executeQuery()) {
                r.next();
                nr = r.getInt(1);
            }
        }
        try (PreparedStatement s = c.prepareStatement(
                "INSERT INTO run_event (run_id, nr, time, type, data) VALUES (?,?,?,?,?)")) {
            s.setString(1, laufId);
            s.setInt(2, nr);
            s.setString(3, zeit.toString());
            s.setString(4, typ);
            s.setString(5, daten);
            s.executeUpdate();
        }
        return nr;
    }

    public List<LaufEreignis> ereignisseNach(String laufId, int nr) {
        List<LaufEreignis> liste = new ArrayList<>();
        try (Connection c = dataSource.getConnection();
                PreparedStatement s = c.prepareStatement(
                        "SELECT nr, time, type, data FROM run_event WHERE run_id = ? AND nr > ? ORDER BY nr")) {
            s.setString(1, laufId);
            s.setInt(2, nr);
            try (ResultSet r = s.executeQuery()) {
                while (r.next()) {
                    liste.add(new LaufEreignis(r.getInt(1), Instant.parse(r.getString(2)), r.getString(3),
                            r.getString(4)));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Ereignisse nicht lesbar: " + e.getMessage(), e);
        }
        return liste;
    }

    private void ausfuehren(String sql, Object... parameter) {
        try (Connection c = dataSource.getConnection(); PreparedStatement s = c.prepareStatement(sql)) {
            for (int i = 0; i < parameter.length; i++) {
                s.setObject(i + 1, parameter[i]);
            }
            s.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Schreiben in die Datenbank fehlgeschlagen: " + e.getMessage(), e);
        }
    }

    private static Lauf lesen(ResultSet r) throws SQLException {
        String klasse = r.getString("error_class");
        return new Lauf(
                r.getString("id"),
                r.getString("scenario_id"),
                r.getString("scenario_version"),
                r.getString("package_version"),
                r.getString("name"),
                r.getInt("data_mode") != 0,
                LaufStatus.von(r.getString("status")),
                klasse == null ? null : Fehlerklasse.von(klasse),
                r.getString("error_message"),
                Instant.parse(r.getString("created_at")),
                zeit(r.getString("started_at")),
                zeit(r.getString("finished_at")),
                LaufModus.von(r.getString("mode")),
                r.getString("undo_of"));
    }

    private static Instant zeit(String wert) {
        return wert == null ? null : Instant.parse(wert);
    }
}
