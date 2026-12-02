package com.echoton.basis.run;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * An event in the format of the backend and runtime interface (ADR 0001, version {@value #VERSION}).
 * The reporter's stdout line and the body of the loopback endpoint are identical.
 */
public record RuntimeEvent(EventType type, JsonNode json) {

    public static final int VERSION = 1;

    public String text(String field) {
        JsonNode node = json.path(field);
        return node.isTextual() ? node.asText() : null;
    }
}
