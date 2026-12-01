package com.echoton.basis.testpackage;

import com.fasterxml.jackson.annotation.JsonValue;

/** Whether the undo of a scenario is full, partial or not possible, see GLOSSARY "Reversibilität". */
public enum Reversibility {
    FULL("full"),
    PARTIAL("partial"),
    NONE("none");

    private final String value;

    Reversibility(String value) {
        this.value = value;
    }

    @JsonValue
    public String value() {
        return value;
    }

    /** Returns {@code null} for an unknown value. */
    public static Reversibility from(String value) {
        for (Reversibility r : values()) {
            if (r.value.equals(value)) {
                return r;
            }
        }
        return null;
    }
}
