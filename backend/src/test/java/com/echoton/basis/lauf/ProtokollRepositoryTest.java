package com.echoton.basis.lauf;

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
class ProtokollRepositoryTest {

    @Inject
    ProtokollRepository protokoll;
    @Inject
    LaufRepository laeufe;
    @Inject
    DataSource dataSource;
    @Inject
    ObjectMapper json;

    private String neuerLauf() {
        String id = UUID.randomUUID().toString();
        laeufe.anlegen(new Lauf(id, "antrag-anlegen", "abc", "1.2.3", null, false, LaufStatus.WARTEND, null, null, Instant.now(),
                null, null));
        return id;
    }

    @Test
    void eintraegeSindSofortPersistiertUndGeordnet() throws Exception {
        String id = neuerLauf();
        var params = json.readTree("{\"antragId\":\"4711\",\"liste\":[1,2],\"text\":\"Ünï\\\"code\"}");

        protokoll.anhaengen(id, "antrag", "4711", "undo/antrag.ts", params, Instant.now());
        protokoll.anhaengen(id, "dokument", "d-1", "undo/dokument.ts", json.createObjectNode(), Instant.now());

        // Direkt aus der Datenbank gelesen, nicht über das Repository: so liest ein Prozess nach einem Neustart.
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
        List<UndoEintrag> gelesen = protokoll.laden(id);
        assertEquals(2, gelesen.size());
        assertEquals(params, gelesen.get(0).params());
        assertEquals("dokument", gelesen.get(1).objectType());
    }

    @Test
    void eintragErscheintAlsUndoEreignisImLiveStrom() {
        String id = neuerLauf();

        protokoll.anhaengen(id, "antrag", "4711", "undo/antrag.ts", json.createObjectNode(), Instant.now());

        List<LaufEreignis> ereignisse = laeufe.ereignisseNach(id, 0);
        assertEquals(1, ereignisse.size());
        assertEquals("undo", ereignisse.get(0).typ());
        assertTrue(ereignisse.get(0).daten().contains("\"id\":\"4711\""));
    }

    @Test
    void protokolleAndererLaeufeBleibenGetrennt() {
        String a = neuerLauf();
        String b = neuerLauf();
        protokoll.anhaengen(a, "antrag", "1", "h", json.createObjectNode(), Instant.now());

        assertEquals(1, protokoll.laden(a).size());
        assertTrue(protokoll.laden(b).isEmpty());
    }
}
