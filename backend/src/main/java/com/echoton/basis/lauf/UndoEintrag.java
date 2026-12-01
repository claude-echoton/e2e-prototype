package com.echoton.basis.lauf;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;

/** Eintrag im Lauf-Protokoll (ADR 0002). */
public record UndoEintrag(int nr, Instant zeit, String typ, String id, String handler, JsonNode params) {
}
