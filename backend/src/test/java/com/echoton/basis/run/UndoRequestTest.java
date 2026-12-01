package com.echoton.basis.run;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class UndoRequestTest {

    @Test
    void contractFixtureIsValid() throws IOException {
        UndoRequest a = UndoRequest.read(Files.readString(Path.of("../contract/v1/loopback-undo.json")));

        assertEquals("antrag", a.objectType());
        assertEquals("4711", a.id());
        assertEquals("undo/antrag.ts", a.handler());
        assertEquals("4711", a.params().path("antragId").asText());
    }

    @Test
    void paramsAreOptionalAndEmpty() {
        UndoRequest a = UndoRequest.read("{\"basis\":1,\"objectType\":\"t\",\"id\":\"1\",\"handler\":\"h\"}");

        assertTrue(a.params().isObject());
        assertEquals(0, a.params().size());
    }

    @Test
    void invalidEntriesAreRejected() {
        for (String body : new String[] { "nothing", "[]", "{\"objectType\":\"t\",\"id\":\"1\",\"handler\":\"h\"}",
                "{\"basis\":2,\"objectType\":\"t\",\"id\":\"1\",\"handler\":\"h\"}",
                "{\"basis\":1,\"id\":\"1\",\"handler\":\"h\"}",
                "{\"basis\":1,\"objectType\":\"t\",\"id\":\"\",\"handler\":\"h\"}",
                "{\"basis\":1,\"objectType\":\"t\",\"id\":4711,\"handler\":\"h\"}",
                "{\"basis\":1,\"objectType\":\"t\",\"id\":\"1\"}",
                "{\"basis\":1,\"objectType\":\"t\",\"id\":\"1\",\"handler\":\"h\",\"params\":[1]}" }) {
            assertThrows(InvalidEventException.class, () -> UndoRequest.read(body), body);
        }
    }
}
