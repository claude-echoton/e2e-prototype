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
            s.execute("INSERT INTO run (id, scenario_id, package_version, status, created_at, finished_at) "
                    + "VALUES ('alt', 'antrag-anlegen', '1.0.0', 'passed', '2026-01-01T00:00:00Z', '2026-01-01T00:01:00Z')");
            s.execute("INSERT INTO run_log (run_id, nr, time, object_type, object_id, handler, params) "
                    + "VALUES ('alt', 1, '2026-01-01T00:00:30Z', 'antrag', '4711', 'undo/antrag.ts', '{\"a\":1}')");
        }

        flyway(url, "latest").migrate();

        try (Connection c = DriverManager.getConnection(url);
                Statement s = c.createStatement();
                ResultSet r = s.executeQuery("SELECT object_id, handler, params, status, message, resolved_at "
                        + "FROM run_log WHERE run_id = 'alt'")) {
            assertTrue(r.next());
            assertEquals("4711", r.getString(1));
            assertEquals("undo/antrag.ts", r.getString(2));
            assertEquals("{\"a\":1}", r.getString(3));
            assertEquals("open", r.getString(4), "alter Eintrag gilt als offen und damit als ausführbar");
            assertEquals(null, r.getString(5));
            assertEquals(null, r.getString(6));
            assertFalse(r.next());
        }
        try (Connection c = DriverManager.getConnection(url);
                Statement s = c.createStatement();
                ResultSet r = s.executeQuery("SELECT mode, undo_of, data_mode FROM run WHERE id = 'alt'")) {
            assertTrue(r.next());
            assertEquals("run", r.getString(1));
            assertEquals(null, r.getString(2));
        }
    }

    @Test
    void abgebrochenerLaufAusAltemStandBekommtDieFehlerklasseAbbruch() throws Exception {
        String url = "jdbc:sqlite:" + verzeichnis.resolve("db3.sqlite");
        flyway(url, "5").migrate();
        try (Connection c = DriverManager.getConnection(url); Statement s = c.createStatement()) {
            s.execute("INSERT INTO run (id, scenario_id, package_version, status, error_message, created_at) VALUES "
                    + "('abgebrochen', 'a', '1.0.0', 'failed', 'Vom Nutzer abgebrochen', '2026-01-01T00:00:00Z'), "
                    + "('kaputt', 'a', '1.0.0', 'failed', 'Zeitlimit überschritten', '2026-01-01T00:00:00Z')");
        }

        flyway(url, "latest").migrate();

        try (Connection c = DriverManager.getConnection(url);
                Statement s = c.createStatement();
                ResultSet r = s.executeQuery("SELECT id, error_class FROM run ORDER BY id")) {
            assertTrue(r.next());
            assertEquals("abgebrochen", r.getString(1));
            assertEquals("abort", r.getString(2));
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
