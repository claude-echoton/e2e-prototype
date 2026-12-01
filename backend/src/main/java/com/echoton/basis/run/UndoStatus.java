package com.echoton.basis.run;

import com.fasterxml.jackson.annotation.JsonValue;

/**
 * State of a run log entry. Open entries are those not yet or unsuccessfully reverted: a failed counter-step can be
 * retried, a skipped one (state differs) cannot.
 */
public enum UndoStatus {
    OPEN("open"),
    REVERTED("reverted"),
    SKIPPED("skipped"),
    FAILED("failed"),
    DISCARDED("discarded");

    private final String value;

    UndoStatus(String value) {
        this.value = value;
    }

    @JsonValue
    public String value() {
        return value;
    }

    public boolean open() {
        return this == OPEN || this == FAILED;
    }

    public static UndoStatus from(String value) {
        for (UndoStatus s : values()) {
            if (s.value.equals(value)) {
                return s;
            }
        }
        throw new IllegalArgumentException("Unknown undo status: " + value);
    }
}
