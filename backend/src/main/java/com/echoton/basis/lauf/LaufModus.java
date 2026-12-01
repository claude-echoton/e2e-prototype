package com.echoton.basis.lauf;

import com.fasterxml.jackson.annotation.JsonValue;

/** Ein Lauf führt entweder ein Szenario aus oder baut die Objekte eines früheren Laufs zurück (ADR 0002). */
public enum LaufModus {
    LAUF("lauf"),
    UNDO("undo");

    private final String wert;

    LaufModus(String wert) {
        this.wert = wert;
    }

    @JsonValue
    public String wert() {
        return wert;
    }

    public static LaufModus von(String wert) {
        for (LaufModus m : values()) {
            if (m.wert.equals(wert)) {
                return m;
            }
        }
        throw new IllegalArgumentException("Unbekannter Modus: " + wert);
    }
}
