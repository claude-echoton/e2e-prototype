package com.echoton.basis.lauf;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * Ein Ereignis im Format der Schnittstelle Backend und Runtime (ADR 0001, Version {@value #VERSION}).
 * Stdout-Zeile des Reporters und Body des Loopback-Endpunkts sind identisch.
 */
public record Ereignis(String typ, JsonNode json) {

    public static final int VERSION = 1;

    public String text(String feld) {
        JsonNode knoten = json.path(feld);
        return knoten.isTextual() ? knoten.asText() : null;
    }
}
