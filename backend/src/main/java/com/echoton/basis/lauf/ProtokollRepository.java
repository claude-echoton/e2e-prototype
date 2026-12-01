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
import java.util.List;
import javax.sql.DataSource;

/** Lauf-Protokoll in SQLite (ADR 0002). */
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
                            "SELECT COALESCE(MAX(nr), 0) + 1 FROM lauf_undo WHERE lauf_id = ?")) {
                        s.setString(1, laufId);
                        try (ResultSet r = s.executeQuery()) {
                            r.next();
                            nr = r.getInt(1);
                        }
                    }
                    UndoEintrag eintrag = new UndoEintrag(nr, zeit, typ, objektId, handler, params);
                    try (PreparedStatement s = c.prepareStatement("INSERT INTO lauf_undo "
                            + "(lauf_id, nr, zeit, typ, objekt_id, handler, params) VALUES (?,?,?,?,?,?,?)")) {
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
                PreparedStatement s = c.prepareStatement("SELECT nr, zeit, typ, objekt_id, handler, params "
                        + "FROM lauf_undo WHERE lauf_id = ? ORDER BY nr")) {
            s.setString(1, laufId);
            try (ResultSet r = s.executeQuery()) {
                while (r.next()) {
                    liste.add(new UndoEintrag(r.getInt(1), Instant.parse(r.getString(2)), r.getString(3),
                            r.getString(4), r.getString(5), json.readTree(r.getString(6))));
                }
            }
        } catch (SQLException | JsonProcessingException e) {
            throw new IllegalStateException("Protokoll nicht lesbar: " + e.getMessage(), e);
        }
        return liste;
    }

    private ObjectNode ereignis(UndoEintrag e) {
        ObjectNode knoten = json.createObjectNode();
        knoten.put("basis", Ereignis.VERSION).put("typ", "undo").put("nr", e.nr());
        knoten.put("objektTyp", e.typ()).put("id", e.id()).put("handler", e.handler());
        knoten.set("params", e.params());
        return knoten;
    }
}
