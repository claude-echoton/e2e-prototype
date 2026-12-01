package com.echoton.basis.lauf;

import java.time.Instant;

/**
 * {@code szenarioVersion} ist der Hash des Szenariotexts zum Startzeitpunkt, bei Altläufen {@code null}.
 * {@code undoVon} ist beim Modus {@link LaufModus#UNDO} der Lauf, dessen Protokoll zurückgebaut wird, sonst {@code null}.
 */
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
        Instant beendetAm,
        LaufModus modus,
        String undoVon) {

    public Lauf(String id, String szenarioId, String szenarioVersion, String paketVersion, String name,
            boolean datenModus, LaufStatus status, Fehlerklasse fehlerklasse, String fehlermeldung,
            Instant angelegtAm, Instant gestartetAm, Instant beendetAm) {
        this(id, szenarioId, szenarioVersion, paketVersion, name, datenModus, status, fehlerklasse, fehlermeldung, angelegtAm,
                gestartetAm, beendetAm, LaufModus.LAUF, null);
    }
}
