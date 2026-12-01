package com.echoton.basis.run;

import com.fasterxml.jackson.annotation.JsonValue;

public enum RunStatus {
    WAITING("waiting"),
    RUNNING("running"),
    PASSED("passed"),
    FAILED("failed");

    private final String value;

    RunStatus(String value) {
        this.value = value;
    }

    @JsonValue
    public String value() {
        return value;
    }

    public boolean finished() {
        return this == PASSED || this == FAILED;
    }

    public static RunStatus from(String value) {
        for (RunStatus s : values()) {
            if (s.value.equals(value)) {
                return s;
            }
        }
        throw new IllegalArgumentException("Unknown status: " + value);
    }
}
