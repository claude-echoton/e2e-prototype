package com.echoton.basis.run;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class TimeLimitTest {

    @Test
    void withoutManifestValueInstanceDefaultApplies() {
        assertEquals(Duration.ofMinutes(10), RunOrchestrator.timeLimit(Optional.empty(), null, 10));
    }

    @Test
    void scenarioTimeLimitOverridesDefault() {
        assertEquals(Duration.ofMinutes(25), RunOrchestrator.timeLimit(Optional.empty(), 25, 10));
    }

    @Test
    void technicalOverrideTakesPrecedence() {
        assertEquals(Duration.ofSeconds(3), RunOrchestrator.timeLimit(Optional.of(3), 25, 10));
    }
}
