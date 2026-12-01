package com.echoton.basis.paket;

import com.fasterxml.jackson.annotation.JsonValue;

/** Ob das Undo eines Szenarios vollständig, teilweise oder nicht möglich ist, siehe GLOSSARY "Reversibilität". */
public enum Reversibilitaet {
    VOLLSTAENDIG("vollstaendig"),
    TEILWEISE("teilweise"),
    NICHT_MOEGLICH("nicht-moeglich");

    private final String wert;

    Reversibilitaet(String wert) {
        this.wert = wert;
    }

    @JsonValue
    public String wert() {
        return wert;
    }

    /** Liefert {@code null} für einen unbekannten Wert. */
    public static Reversibilitaet von(String wert) {
        for (Reversibilitaet r : values()) {
            if (r.wert.equals(wert)) {
                return r;
            }
        }
        return null;
    }
}
