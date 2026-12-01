package com.echoton.basis.run;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;

/** Body of {@code POST /internal/runs/<run-id>/undo}, contract: {@code contract/v1/loopback-undo.json}. */
public record UndoRequest(String objectType, String id, String handler, JsonNode params) {

    private static final ObjectMapper JSON = new ObjectMapper();

    public static UndoRequest read(String body) {
        JsonNode json;
        try {
            json = JSON.readTree(body);
        } catch (JsonProcessingException e) {
            throw new InvalidEventException("Undo-Eintrag ist kein gültiges JSON");
        }
        if (json == null || !json.isObject()) {
            throw new InvalidEventException("Undo-Eintrag muss ein JSON-Objekt sein");
        }
        if (!json.path("basis").isInt() || json.path("basis").asInt() != RuntimeEvent.VERSION) {
            throw new InvalidEventException("Version nicht unterstützt: " + json.path("basis") + " (erwartet "
                    + RuntimeEvent.VERSION + ")");
        }
        JsonNode params = json.has("params") ? json.get("params") : JsonNodeFactory.instance.objectNode();
        if (!params.isObject()) {
            throw new InvalidEventException("Undo-Eintrag: 'params' muss ein Objekt sein");
        }
        return new UndoRequest(requiredText(json, "objectType"), requiredText(json, "id"), requiredText(json, "handler"), params);
    }

    private static String requiredText(JsonNode json, String field) {
        JsonNode value = json.path(field);
        if (!value.isTextual() || value.asText().isBlank()) {
            throw new InvalidEventException("Undo-Eintrag braucht '" + field + "' als nicht leeren Text");
        }
        return value.asText();
    }
}
