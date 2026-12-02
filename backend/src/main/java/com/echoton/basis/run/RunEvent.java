package com.echoton.basis.run;

import java.time.Instant;

/** Stored event of a run. {@code data} is the JSON in the interface format (ADR 0001). */
public record RunEvent(int nr, Instant time, String type, String data) {

    public boolean is(EventType expected) {
        return type.equals(expected.value());
    }
}
