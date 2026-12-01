package com.echoton.basis.lauf;

import java.time.Instant;

/** {@code szenarioVersion} ist der Hash des Szenariotexts zum Startzeitpunkt, bei Altläufen {@code null}. */
public record Lauf(
        String id,
        String szenarioId,
        String szenarioVersion,
        String paketVersion,
        String name,
        boolean datenModus,
        LaufStatus status,
        Fehlerklasse fehlerklasse,
        String fehlermeldung,
        Instant angelegtAm,
        Instant gestartetAm,
        Instant beendetAm) {
}
