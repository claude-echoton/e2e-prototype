package com.echoton.basis.run;

import java.time.Instant;

/**
 * {@code scenarioVersion} is the hash of the scenario text at start time, {@code null} for legacy runs.
 * {@code undoOf} is, in mode {@link RunMode#UNDO}, the run whose run log is being reverted, otherwise {@code null}.
 */
public record Run(
        String id,
        String scenarioId,
        String scenarioVersion,
        String packageVersion,
        String name,
        boolean dataMode,
        RunStatus status,
        ErrorClass errorClass,
        String errorMessage,
        Instant createdAt,
        Instant startedAt,
        Instant finishedAt,
        RunMode mode,
        String undoOf) {

    public Run(String id, String scenarioId, String scenarioVersion, String packageVersion, String name,
            boolean dataMode, RunStatus status, ErrorClass errorClass, String errorMessage,
            Instant createdAt, Instant startedAt, Instant finishedAt) {
        this(id, scenarioId, scenarioVersion, packageVersion, name, dataMode, status, errorClass, errorMessage, createdAt,
                startedAt, finishedAt, RunMode.RUN, null);
    }
}
