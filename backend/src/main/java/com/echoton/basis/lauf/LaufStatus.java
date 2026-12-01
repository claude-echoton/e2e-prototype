package com.echoton.basis.lauf;

import com.fasterxml.jackson.annotation.JsonValue;

public enum LaufStatus {
    WARTEND("waiting"),
    LAEUFT("running"),
    BESTANDEN("passed"),
    FEHLGESCHLAGEN("failed");

    private final String wert;

    LaufStatus(String wert) {
        this.wert = wert;
    }

    @JsonValue
    public String wert() {
        return wert;
    }

    public boolean beendet() {
        return this == BESTANDEN || this == FEHLGESCHLAGEN;
    }

    public static LaufStatus von(String wert) {
        for (LaufStatus s : values()) {
            if (s.wert.equals(wert)) {
                return s;
            }
        }
        throw new IllegalArgumentException("Unbekannter Status: " + wert);
    }
}
