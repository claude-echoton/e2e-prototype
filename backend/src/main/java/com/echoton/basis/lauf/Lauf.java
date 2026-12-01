package com.echoton.basis.lauf;

import java.time.Instant;

/**
 * {@code scenarioVersion} ist der Hash des Szenariotexts zum Startzeitpunkt, bei Altläufen {@code null}.
 * {@code undoOf} ist beim Modus {@link LaufModus#UNDO} der Lauf, dessen Protokoll zurückgebaut wird, sonst {@code null}.
 */
public record Lauf(
        String id,
        String scenarioId,
        String scenarioVersion,
        String packageVersion,
        String name,
        boolean dataMode,
        LaufStatus status,
        Fehlerklasse errorClass,
        String errorMessage,
        Instant createdAt,
        Instant startedAt,
        Instant finishedAt,
        LaufModus mode,
        String undoOf) {

    public Lauf(String id, String scenarioId, String scenarioVersion, String packageVersion, String name,
            boolean dataMode, LaufStatus status, Fehlerklasse errorClass, String errorMessage,
            Instant createdAt, Instant startedAt, Instant finishedAt) {
        this(id, scenarioId, scenarioVersion, packageVersion, name, dataMode, status, errorClass, errorMessage, createdAt,
                startedAt, finishedAt, LaufModus.LAUF, null);
    }
}
