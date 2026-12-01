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

    private static final String SPALTEN = "id, szenario_id, szenario_version, paket_version, name, daten_modus, "
            + "status, fehlerklasse, fehlermeldung, angelegt_am, gestartet_am, beendet_am, modus, undo_von";

    @Inject
    DataSource dataSource;

    public void anlegen(Lauf lauf) {
        ausfuehren("INSERT INTO lauf (id, szenario_id, szenario_version, paket_version, name, daten_modus, status, "
                + "angelegt_am, modus, undo_von) VALUES (?,?,?,?,?,?,?,?,?,?)",
                lauf.id(), lauf.szenarioId(), lauf.szenarioVersion(), lauf.paketVersion(), lauf.name(),
                lauf.datenModus() ? 1 : 0, lauf.status().wert(), lauf.angelegtAm().toString(), lauf.modus().wert(),
                lauf.undoVon());
    }

    public List<Lauf> historie(int limit) {
        List<Lauf> laeufe = new ArrayList<>();
        try (Connection c = dataSource.getConnection();
                PreparedStatement s = c.prepareStatement(
                        "SELECT " + SPALTEN + " FROM lauf ORDER BY angelegt_am DESC, rowid DESC LIMIT ?")) {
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
                PreparedStatement s = c.prepareStatement("SELECT id FROM lauf WHERE beendet_am IS NOT NULL "
                        + "AND beendet_am < ? AND NOT EXISTS (SELECT 1 FROM lauf_undo u WHERE u.lauf_id = lauf.id "
                        + "AND u.status IN ('offen', 'fehlgeschlagen'))")) {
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
                            "SELECT 1 FROM lauf_undo WHERE lauf_id = ? AND status IN ('offen', 'fehlgeschlagen') LIMIT 1")) {
                        s.setString(1, id);
                        try (ResultSet r = s.executeQuery()) {
                            if (r.next()) {
                                c.rollback();
                                return false;
                            }
                        }
                    }
                    try (PreparedStatement s = c.prepareStatement("DELETE FROM lauf_undo WHERE lauf_id = ?")) {
                        s.setString(1, id);
                        s.executeUpdate();
                    }
                    try (PreparedStatement s = c.prepareStatement("DELETE FROM lauf_ereignis WHERE lauf_id = ?")) {
                        s.setString(1, id);
                        s.executeUpdate();
                    }
                    try (PreparedStatement s = c.prepareStatement("DELETE FROM lauf WHERE id = ?")) {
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
                PreparedStatement s = c.prepareStatement("SELECT " + SPALTEN + " FROM lauf WHERE id = ?")) {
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
                PreparedStatement s = c.prepareStatement("SELECT " + SPALTEN + " FROM lauf l WHERE l.rowid = ("
                        + "SELECT x.rowid FROM lauf x WHERE x.szenario_id = l.szenario_id AND x.modus = 'lauf' "
                        + "ORDER BY x.angelegt_am DESC, x.rowid DESC LIMIT 1) AND l.modus = 'lauf' ORDER BY l.szenario_id");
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
        ausfuehren("UPDATE lauf SET status = ?, gestartet_am = ? WHERE id = ?", LaufStatus.LAEUFT.wert(),
                zeit.toString(), id);
    }

    public void abschliessen(String id, LaufStatus status, Fehlerklasse klasse, String meldung, Instant zeit) {
        ausfuehren("UPDATE lauf SET status = ?, fehlerklasse = ?, fehlermeldung = ?, beendet_am = ? WHERE id = ?",
                status.wert(), klasse == null ? null : klasse.wert(), meldung, zeit.toString(), id);
    }

    /** Läufe, die ein Neustart oder Absturz unterbrochen hat, gelten als fehlgeschlagen. Liefert ihre IDs. */
    public List<String> unterbrocheneAbschliessen(String meldung, Instant zeit) {
        List<String> ids = new ArrayList<>();
        try (Connection c = dataSource.getConnection();
                PreparedStatement s = c.prepareStatement("SELECT id FROM lauf WHERE status IN (?, ?)")) {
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
                "SELECT COALESCE(MAX(nr), 0) + 1 FROM lauf_ereignis WHERE lauf_id = ?")) {
            s.setString(1, laufId);
            try (ResultSet r = s.executeQuery()) {
                r.next();
                nr = r.getInt(1);
            }
        }
        try (PreparedStatement s = c.prepareStatement(
                "INSERT INTO lauf_ereignis (lauf_id, nr, zeit, typ, daten) VALUES (?,?,?,?,?)")) {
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
                        "SELECT nr, zeit, typ, daten FROM lauf_ereignis WHERE lauf_id = ? AND nr > ? ORDER BY nr")) {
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
        String klasse = r.getString("fehlerklasse");
        return new Lauf(
                r.getString("id"),
                r.getString("szenario_id"),
                r.getString("szenario_version"),
                r.getString("paket_version"),
                r.getString("name"),
                r.getInt("daten_modus") != 0,
                LaufStatus.von(r.getString("status")),
                klasse == null ? null : Fehlerklasse.von(klasse),
                r.getString("fehlermeldung"),
                Instant.parse(r.getString("angelegt_am")),
                zeit(r.getString("gestartet_am")),
                zeit(r.getString("beendet_am")),
                LaufModus.von(r.getString("modus")),
                r.getString("undo_von"));
    }

    private static Instant zeit(String wert) {
        return wert == null ? null : Instant.parse(wert);
    }
}
