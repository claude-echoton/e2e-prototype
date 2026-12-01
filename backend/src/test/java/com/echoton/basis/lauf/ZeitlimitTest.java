package com.echoton.basis.lauf;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ZeitlimitTest {

    @Test
    void ohneManifestWertGiltDerDefaultDerInstanz() {
        assertEquals(Duration.ofMinutes(10), LaufOrchestrator.zeitlimit(Optional.empty(), null, 10));
    }

    @Test
    void zeitlimitDesSzenariosUeberschreibtDenDefault() {
        assertEquals(Duration.ofMinutes(25), LaufOrchestrator.zeitlimit(Optional.empty(), 25, 10));
    }

    @Test
    void technischeUeberschreibungGehtVor() {
        assertEquals(Duration.ofSeconds(3), LaufOrchestrator.zeitlimit(Optional.of(3), 25, 10));
    }
}
