package com.echoton.basis.lauf;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;

/** Eintrag im Lauf-Protokoll (ADR 0002) mit dem Ergebnis des Undo, soweit es gelaufen ist. */
public record UndoEintrag(int nr, Instant zeit, String typ, String id, String handler, JsonNode params,
        UndoStatus status, String meldung) {

    public UndoEintrag(int nr, Instant zeit, String typ, String id, String handler, JsonNode params) {
        this(nr, zeit, typ, id, handler, params, UndoStatus.OFFEN, null);
    }
}
