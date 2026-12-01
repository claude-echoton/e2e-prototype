package com.echoton.basis.lauf;

import com.fasterxml.jackson.annotation.JsonValue;

/** Grobe Einordnung eines fehlgeschlagenen oder abgebrochenen Laufs, siehe GLOSSARY "Fehlerklasse". */
public enum Fehlerklasse {
    ASSERTION("assertion"),
    UMGEBUNG("environment"),
    TOOL("tool"),
    ABBRUCH("abort");

    private final String wert;

    Fehlerklasse(String wert) {
        this.wert = wert;
    }

    @JsonValue
    public String wert() {
        return wert;
    }

    public static Fehlerklasse von(String wert) {
        for (Fehlerklasse k : values()) {
            if (k.wert.equals(wert)) {
                return k;
            }
        }
        throw new IllegalArgumentException("Unbekannte Fehlerklasse: " + wert);
    }
}
