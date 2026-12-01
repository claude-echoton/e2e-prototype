package com.echoton.basis.lauf;

import com.fasterxml.jackson.annotation.JsonValue;

/**
 * Stand eines Eintrags im Lauf-Protokoll. Offen sind Einträge, die noch nicht oder erfolglos zurückgebaut wurden:
 * Ein fehlgeschlagener Gegenschritt lässt sich wiederholen, ein übersprungener (Zustand weicht ab) nicht.
 */
public enum UndoStatus {
    OFFEN("offen"),
    ZURUECKGEBAUT("zurueckgebaut"),
    UEBERSPRUNGEN("uebersprungen"),
    FEHLGESCHLAGEN("fehlgeschlagen"),
    VERWORFEN("verworfen");

    private final String wert;

    UndoStatus(String wert) {
        this.wert = wert;
    }

    @JsonValue
    public String wert() {
        return wert;
    }

    public boolean offen() {
        return this == OFFEN || this == FEHLGESCHLAGEN;
    }

    public static UndoStatus von(String wert) {
        for (UndoStatus s : values()) {
            if (s.wert.equals(wert)) {
                return s;
            }
        }
        throw new IllegalArgumentException("Unbekannter Undo-Status: " + wert);
    }
}
