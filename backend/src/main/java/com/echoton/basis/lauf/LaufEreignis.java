package com.echoton.basis.lauf;

import java.time.Instant;

/** Gespeichertes Ereignis eines Laufs. {@code daten} ist das JSON im Format der Schnittstelle (ADR 0001). */
public record LaufEreignis(int nr, Instant zeit, String typ, String daten) {
}
