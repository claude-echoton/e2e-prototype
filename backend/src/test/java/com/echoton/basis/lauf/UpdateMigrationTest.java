package com.echoton.basis.lauf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Ein Update mit neuen Migrationen lässt Daten eines älteren Stands intakt, auch offene Undo-Einträge. */
class UpdateMigrationTest {

    @TempDir
    Path verzeichnis;

    private Flyway flyway(String url, String ziel) {
        return Flyway.configure().dataSource(url, null, null).locations("classpath:db/migration").target(ziel).load();
    }

    @Test
    void offeneUndoEintraegeBleibenNachDemUpdateAusfuehrbar() throws Exception {
        String url = "jdbc:sqlite:" + verzeichnis.resolve("db.sqlite");
        // Stand der ersten Auslieferung mit Protokoll: V2
        flyway(url, "2").migrate();
        try (Connection c = DriverManager.getConnection(url); Statement s = c.createStatement()) {
            s.execute("INSERT INTO lauf (id, szenario_id, paket_version, status, angelegt_am, beendet_am) "
                    + "VALUES ('alt', 'antrag-anlegen', '1.0.0', 'bestanden', '2026-01-01T00:00:00Z', '2026-01-01T00:01:00Z')");
            s.execute("INSERT INTO lauf_undo (lauf_id, nr, zeit, typ, objekt_id, handler, params) "
                    + "VALUES ('alt', 1, '2026-01-01T00:00:30Z', 'antrag', '4711', 'undo/antrag.ts', '{\"a\":1}')");
        }

        flyway(url, "latest").migrate();

        try (Connection c = DriverManager.getConnection(url);
                Statement s = c.createStatement();
                ResultSet r = s.executeQuery("SELECT objekt_id, handler, params, status, meldung, erledigt_am "
                        + "FROM lauf_undo WHERE lauf_id = 'alt'")) {
            assertTrue(r.next());
            assertEquals("4711", r.getString(1));
            assertEquals("undo/antrag.ts", r.getString(2));
            assertEquals("{\"a\":1}", r.getString(3));
            assertEquals("offen", r.getString(4), "alter Eintrag gilt als offen und damit als ausführbar");
            assertEquals(null, r.getString(5));
            assertEquals(null, r.getString(6));
            assertFalse(r.next());
        }
        try (Connection c = DriverManager.getConnection(url);
                Statement s = c.createStatement();
                ResultSet r = s.executeQuery("SELECT modus, undo_von, daten_modus FROM lauf WHERE id = 'alt'")) {
            assertTrue(r.next());
            assertEquals("lauf", r.getString(1));
            assertEquals(null, r.getString(2));
        }
    }

    @Test
    void abgebrochenerLaufAusAltemStandBekommtDieFehlerklasseAbbruch() throws Exception {
        String url = "jdbc:sqlite:" + verzeichnis.resolve("db3.sqlite");
        flyway(url, "5").migrate();
        try (Connection c = DriverManager.getConnection(url); Statement s = c.createStatement()) {
            s.execute("INSERT INTO lauf (id, szenario_id, paket_version, status, fehlermeldung, angelegt_am) VALUES "
                    + "('abgebrochen', 'a', '1.0.0', 'fehlgeschlagen', 'Vom Nutzer abgebrochen', '2026-01-01T00:00:00Z'), "
                    + "('kaputt', 'a', '1.0.0', 'fehlgeschlagen', 'Zeitlimit überschritten', '2026-01-01T00:00:00Z')");
        }

        flyway(url, "latest").migrate();

        try (Connection c = DriverManager.getConnection(url);
                Statement s = c.createStatement();
                ResultSet r = s.executeQuery("SELECT id, fehlerklasse FROM lauf ORDER BY id")) {
            assertTrue(r.next());
            assertEquals("abgebrochen", r.getString(1));
            assertEquals("abbruch", r.getString(2));
            assertTrue(r.next());
            assertEquals(null, r.getString(2));
        }
    }

    @Test
    void erneutesMigrierenAendertNichts() {
        String url = "jdbc:sqlite:" + verzeichnis.resolve("db2.sqlite");
        flyway(url, "latest").migrate();
        assertEquals(0, flyway(url, "latest").migrate().migrationsExecuted);
    }
}
