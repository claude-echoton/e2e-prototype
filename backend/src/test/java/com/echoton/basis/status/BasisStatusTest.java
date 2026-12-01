package com.echoton.basis.status;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

/** Module seam test, see README "Test-Konventionen". */
@QuarkusTest
class BasisStatusTest {

    @Inject
    BasisStatus basisStatus;

    @Test
    void currentReportsPlaceholderStatus() {
        assertEquals("platzhalter", basisStatus.current().status());
    }
}
