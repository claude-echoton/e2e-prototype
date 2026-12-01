package com.echoton.basis.lauf;

import java.time.Instant;

public record Lauf(
        String id,
        String szenarioId,
        String paketVersion,
        String name,
        LaufStatus status,
        Fehlerklasse fehlerklasse,
        String fehlermeldung,
        Instant angelegtAm,
        Instant gestartetAm,
        Instant beendetAm) {
}
