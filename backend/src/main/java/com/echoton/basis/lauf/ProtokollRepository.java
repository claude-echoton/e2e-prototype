package com.echoton.basis.lauf;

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

/** Lauf-Protokoll (Tabelle run_log) in SQLite (ADR 0002). */
@ApplicationScoped
public class ProtokollRepository {

    @Inject
    DataSource dataSource;
    @Inject
    ObjectMapper json;

    /** Schreibt Eintrag und Ereignis "undo" in einer Transaktion und kehrt erst nach dem Commit zurück. */
    public UndoEintrag anhaengen(String laufId, String typ, String objektId, String handler, JsonNode params,
            Instant zeit) {
        synchronized (LaufRepository.NUMMERN_LOCK) {
            try (Connection c = dataSource.getConnection()) {
                c.setAutoCommit(false);
                try {
                    int nr;
                    try (PreparedStatement s = c.prepareStatement(
                            "SELECT COALESCE(MAX(nr), 0) + 1 FROM run_log WHERE run_id = ?")) {
                        s.setString(1, laufId);
                        try (ResultSet r = s.executeQuery()) {
                            r.next();
                            nr = r.getInt(1);
                        }
                    }
                    UndoEintrag eintrag = new UndoEintrag(nr, zeit, typ, objektId, handler, params);
                    try (PreparedStatement s = c.prepareStatement("INSERT INTO run_log "
                            + "(run_id, nr, time, object_type, object_id, handler, params) VALUES (?,?,?,?,?,?,?)")) {
                        s.setString(1, laufId);
                        s.setInt(2, nr);
                        s.setString(3, zeit.toString());
                        s.setString(4, typ);
                        s.setString(5, objektId);
                        s.setString(6, handler);
                        s.setString(7, params.toString());
                        s.executeUpdate();
                    }
                    LaufRepository.ereignisEinfuegen(c, laufId, zeit, "undo", ereignis(eintrag).toString());
                    c.commit();
                    return eintrag;
                } catch (SQLException | RuntimeException e) {
                    c.rollback();
                    throw e;
                }
            } catch (SQLException e) {
                throw new IllegalStateException("Undo-Eintrag nicht speicherbar: " + e.getMessage(), e);
            }
        }
    }

    public List<UndoEintrag> laden(String laufId) {
        List<UndoEintrag> liste = new ArrayList<>();
        try (Connection c = dataSource.getConnection();
                PreparedStatement s = c.prepareStatement("SELECT nr, time, object_type, object_id, handler, params, status, "
                        + "message FROM run_log WHERE run_id = ? ORDER BY nr")) {
            s.setString(1, laufId);
            try (ResultSet r = s.executeQuery()) {
                while (r.next()) {
                    liste.add(new UndoEintrag(r.getInt(1), Instant.parse(r.getString(2)), r.getString(3),
                            r.getString(4), r.getString(5), json.readTree(r.getString(6)),
                            UndoStatus.von(r.getString(7)), r.getString(8)));
                }
            }
        } catch (SQLException | JsonProcessingException e) {
            throw new IllegalStateException("Protokoll nicht lesbar: " + e.getMessage(), e);
        }
        return liste;
    }

    /** Noch nicht zurückgebaute oder fehlgeschlagene Einträge in Reihenfolge ihrer Registrierung. */
    public List<UndoEintrag> offene(String laufId) {
        return laden(laufId).stream().filter(e -> e.status().offen()).toList();
    }

    /** Anzahl offener Einträge je beendetem Lauf. */
    public Map<String, Integer> offeneJeLauf() {
        Map<String, Integer> anzahl = new LinkedHashMap<>();
        try (Connection c = dataSource.getConnection();
                PreparedStatement s = c.prepareStatement("SELECT u.run_id, COUNT(*) FROM run_log u "
                        + "JOIN run l ON l.id = u.run_id WHERE l.finished_at IS NOT NULL AND u.status IN ('open', 'failed') "
                        + "GROUP BY u.run_id ORDER BY MAX(l.created_at) DESC, u.run_id");
                ResultSet r = s.executeQuery()) {
            while (r.next()) {
                anzahl.put(r.getString(1), r.getInt(2));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Protokoll nicht lesbar: " + e.getMessage(), e);
        }
        return anzahl;
    }

    /** Ein von offenen Einträgen referenzierter Handler mit Anzahl der Einträge und der betroffenen Läufe. */
    public record OffenerHandler(String handler, int eintraege, int laeufe) {
    }

    /** Alle Handler, die offene oder fehlgeschlagene Einträge (beendeter und laufender Läufe) referenzieren. */
    public List<OffenerHandler> offeneHandler() {
        List<OffenerHandler> liste = new ArrayList<>();
        try (Connection c = dataSource.getConnection();
                PreparedStatement s = c.prepareStatement("SELECT handler, COUNT(*), COUNT(DISTINCT run_id) FROM run_log "
                        + "WHERE status IN ('open', 'failed') GROUP BY handler ORDER BY handler");
                ResultSet r = s.executeQuery()) {
            while (r.next()) {
                liste.add(new OffenerHandler(r.getString(1), r.getInt(2), r.getInt(3)));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Protokoll nicht lesbar: " + e.getMessage(), e);
        }
        return liste;
    }

    /** Liefert {@code false}, wenn der Eintrag fehlt oder nicht offen ist. */
    public boolean ergebnisSetzen(String laufId, int nr, UndoStatus status, String meldung, Instant zeit) {
        return aendern("UPDATE run_log SET status = ?, message = ?, resolved_at = ? "
                + "WHERE run_id = ? AND nr = ? AND status IN ('open', 'failed')", status.wert(), meldung,
                zeit.toString(), laufId, nr) > 0;
    }

    /** Verwirft alle offenen Einträge eines Laufs bewusst. Liefert die Anzahl der verworfenen Einträge. */
    public int verwerfen(String laufId, Instant zeit) {
        return aendern("UPDATE run_log SET status = ?, resolved_at = ? "
                + "WHERE run_id = ? AND status IN ('open', 'failed')", UndoStatus.VERWORFEN.wert(),
                zeit.toString(), laufId);
    }

    private int aendern(String sql, Object... parameter) {
        synchronized (LaufRepository.NUMMERN_LOCK) {
            try (Connection c = dataSource.getConnection(); PreparedStatement s = c.prepareStatement(sql)) {
                for (int i = 0; i < parameter.length; i++) {
                    s.setObject(i + 1, parameter[i]);
                }
                return s.executeUpdate();
            } catch (SQLException e) {
                throw new IllegalStateException("Protokoll nicht schreibbar: " + e.getMessage(), e);
            }
        }
    }

    private ObjectNode ereignis(UndoEintrag e) {
        ObjectNode knoten = json.createObjectNode();
        knoten.put("basis", Ereignis.VERSION).put("type", "undo").put("nr", e.nr());
        knoten.put("objectType", e.objectType()).put("id", e.id()).put("handler", e.handler());
        knoten.set("params", e.params());
        return knoten;
    }
}
