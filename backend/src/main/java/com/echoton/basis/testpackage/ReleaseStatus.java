package com.echoton.basis.testpackage;

import com.fasterxml.jackson.annotation.JsonValue;

/** Release status of a scenario in the manifest. It can only change through a new package. */
public enum ReleaseStatus {
    RELEASED("released"),
    DRAFT("draft");

    private final String value;

    ReleaseStatus(String value) {
        this.value = value;
    }

    @JsonValue
    public String value() {
        return value;
    }

    public static ReleaseStatus from(String text) {
        for (ReleaseStatus f : values()) {
            if (f.value.equals(text)) {
                return f;
            }
        }
        return null;
    }
}
