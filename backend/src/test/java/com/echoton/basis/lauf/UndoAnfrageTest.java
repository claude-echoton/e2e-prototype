package com.echoton.basis.lauf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class UndoAnfrageTest {

    @Test
    void vertragFixtureIstGueltig() throws IOException {
        UndoAnfrage a = UndoAnfrage.lesen(Files.readString(Path.of("../contract/v1/loopback-undo.json")));

        assertEquals("antrag", a.objectType());
        assertEquals("4711", a.id());
        assertEquals("undo/antrag.ts", a.handler());
        assertEquals("4711", a.params().path("antragId").asText());
    }

    @Test
    void paramsSindOptionalUndLeer() {
        UndoAnfrage a = UndoAnfrage.lesen("{\"basis\":1,\"objectType\":\"t\",\"id\":\"1\",\"handler\":\"h\"}");

        assertTrue(a.params().isObject());
        assertEquals(0, a.params().size());
    }

    @Test
    void ungueltigeEintraegeWerdenAbgelehnt() {
        for (String body : new String[] { "nichts", "[]", "{\"objectType\":\"t\",\"id\":\"1\",\"handler\":\"h\"}",
                "{\"basis\":2,\"objectType\":\"t\",\"id\":\"1\",\"handler\":\"h\"}",
                "{\"basis\":1,\"id\":\"1\",\"handler\":\"h\"}",
                "{\"basis\":1,\"objectType\":\"t\",\"id\":\"\",\"handler\":\"h\"}",
                "{\"basis\":1,\"objectType\":\"t\",\"id\":4711,\"handler\":\"h\"}",
                "{\"basis\":1,\"objectType\":\"t\",\"id\":\"1\"}",
                "{\"basis\":1,\"objectType\":\"t\",\"id\":\"1\",\"handler\":\"h\",\"params\":[1]}" }) {
            assertThrows(EreignisFehler.class, () -> UndoAnfrage.lesen(body), body);
        }
    }
}
