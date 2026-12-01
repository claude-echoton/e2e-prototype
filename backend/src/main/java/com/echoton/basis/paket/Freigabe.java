package com.echoton.basis.paket;

import com.fasterxml.jackson.annotation.JsonValue;

/** Freigabestand eines Szenarios im Manifest. Ändern geht nur über ein neues Paket. */
public enum Freigabe {
    RELEASED("released"),
    DRAFT("draft");

    private final String wert;

    Freigabe(String wert) {
        this.wert = wert;
    }

    @JsonValue
    public String wert() {
        return wert;
    }

    public static Freigabe von(String text) {
        for (Freigabe f : values()) {
            if (f.wert.equals(text)) {
                return f;
            }
        }
        return null;
    }
}
