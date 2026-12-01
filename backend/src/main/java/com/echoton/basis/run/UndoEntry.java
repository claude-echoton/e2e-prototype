package com.echoton.basis.run;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;

/** Entry in the run log (ADR 0002) with the undo result, if it has run. */
public record UndoEntry(int nr, Instant time, String objectType, String id, String handler, JsonNode params,
        UndoStatus status, String message) {

    public UndoEntry(int nr, Instant time, String objectType, String id, String handler, JsonNode params) {
        this(nr, time, objectType, id, handler, params, UndoStatus.OPEN, null);
    }
}
