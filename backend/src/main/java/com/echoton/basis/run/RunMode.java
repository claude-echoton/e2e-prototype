package com.echoton.basis.run;

import com.fasterxml.jackson.annotation.JsonValue;

/** A run either executes a scenario or reverts the objects of an earlier run (ADR 0002). */
public enum RunMode {
    RUN("run"),
    UNDO("undo");

    private final String value;

    RunMode(String value) {
        this.value = value;
    }

    @JsonValue
    public String value() {
        return value;
    }

    public static RunMode from(String value) {
        for (RunMode m : values()) {
            if (m.value.equals(value)) {
                return m;
            }
        }
        throw new IllegalArgumentException("Unknown mode: " + value);
    }
}
