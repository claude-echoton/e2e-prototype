package com.echoton.basis.lauf;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;

/** Body von {@code POST /internal/runs/<run-id>/undo}, Vertrag: {@code contract/v1/loopback-undo.json}. */
public record UndoAnfrage(String objectType, String id, String handler, JsonNode params) {

    private static final ObjectMapper JSON = new ObjectMapper();

    public static UndoAnfrage lesen(String body) {
        JsonNode json;
        try {
            json = JSON.readTree(body);
        } catch (JsonProcessingException e) {
            throw new EreignisFehler("Undo-Eintrag ist kein gültiges JSON");
        }
        if (json == null || !json.isObject()) {
            throw new EreignisFehler("Undo-Eintrag muss ein JSON-Objekt sein");
        }
        if (!json.path("basis").isInt() || json.path("basis").asInt() != Ereignis.VERSION) {
            throw new EreignisFehler("Version nicht unterstützt: " + json.path("basis") + " (erwartet "
                    + Ereignis.VERSION + ")");
        }
        JsonNode params = json.has("params") ? json.get("params") : JsonNodeFactory.instance.objectNode();
        if (!params.isObject()) {
            throw new EreignisFehler("Undo-Eintrag: 'params' muss ein Objekt sein");
        }
        return new UndoAnfrage(pflichtText(json, "objectType"), pflichtText(json, "id"), pflichtText(json, "handler"), params);
    }

    private static String pflichtText(JsonNode json, String feld) {
        JsonNode wert = json.path(feld);
        if (!wert.isTextual() || wert.asText().isBlank()) {
            throw new EreignisFehler("Undo-Eintrag braucht '" + feld + "' als nicht leeren Text");
        }
        return wert.asText();
    }
}
