package com.echoton.basis.run;

import com.fasterxml.jackson.annotation.JsonValue;

/** Rough classification of a failed or aborted run, see GLOSSARY "Fehlerklasse". */
public enum ErrorClass {
    ASSERTION("assertion"),
    ENVIRONMENT("environment"),
    TOOL("tool"),
    ABORT("abort");

    private final String value;

    ErrorClass(String value) {
        this.value = value;
    }

    @JsonValue
    public String value() {
        return value;
    }

    public static ErrorClass from(String value) {
        for (ErrorClass k : values()) {
            if (k.value.equals(value)) {
                return k;
            }
        }
        throw new IllegalArgumentException("Unknown error class: " + value);
    }
}
