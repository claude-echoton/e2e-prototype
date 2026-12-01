package com.echoton.basis.paket;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.echoton.basis.paket.Versionsspanne.Version;
import org.junit.jupiter.api.Test;

class VersionsspanneTest {

    private static boolean erlaubt(String spanne, String version) {
        return Versionsspanne.parse(spanne).erlaubt(Version.parse(version));
    }

    @Test
    void vergleichsoperatoren() {
        assertTrue(erlaubt(">=0.1.0 <1.0.0", "0.1.0"));
        assertTrue(erlaubt(">=0.1.0 <1.0.0", "0.99.3"));
        assertFalse(erlaubt(">=0.1.0 <1.0.0", "0.0.9"));
        assertFalse(erlaubt(">=0.1.0 <1.0.0", "1.0.0"));
        assertTrue(erlaubt(">0.1.0", "0.1.1"));
        assertFalse(erlaubt(">0.1.0", "0.1.0"));
        assertTrue(erlaubt("<=1.2.3", "1.2.3"));
        assertFalse(erlaubt("<=1.2.3", "1.2.4"));
        assertTrue(erlaubt(">= 0.1.0, < 1.0.0", "0.5.0"));
    }

    @Test
    void exakteVersion() {
        assertTrue(erlaubt("1.2.3", "1.2.3"));
        assertTrue(erlaubt("=1.2.3", "1.2.3"));
        assertFalse(erlaubt("1.2.3", "1.2.4"));
    }

    @Test
    void caretUndTilde() {
        assertTrue(erlaubt("^1.2.3", "1.9.0"));
        assertFalse(erlaubt("^1.2.3", "2.0.0"));
        assertFalse(erlaubt("^1.2.3", "1.2.2"));
        assertTrue(erlaubt("^0.1.0", "0.1.9"));
        assertFalse(erlaubt("^0.1.0", "0.2.0"));
        assertTrue(erlaubt("^0.0.3", "0.0.3"));
        assertFalse(erlaubt("^0.0.3", "0.0.4"));
        assertTrue(erlaubt("~1.2.3", "1.2.9"));
        assertFalse(erlaubt("~1.2.3", "1.3.0"));
    }

    @Test
    void alternativen() {
        assertTrue(erlaubt("^1.0.0 || ^3.0.0", "3.4.0"));
        assertFalse(erlaubt("^1.0.0 || ^3.0.0", "2.0.0"));
    }

    @Test
    void ungueltigeSpannenWerdenAbgelehnt() {
        for (String spanne : new String[] {"", "  ", "neu", "1.2", ">=1", "1.2.3.4", ">=1.0.0 foo", "1.0.0 ||", ">=1.0.0-beta",
                "99999999999.0.0"}) {
            assertThrows(IllegalArgumentException.class, () -> Versionsspanne.parse(spanne), "Spanne: " + spanne);
        }
        assertThrows(IllegalArgumentException.class, () -> Versionsspanne.parse(null));
    }

    @Test
    void ungueltigeVersionenWerdenAbgelehnt() {
        assertThrows(IllegalArgumentException.class, () -> Version.parse("1.2"));
        assertThrows(IllegalArgumentException.class, () -> Version.parse(null));
        assertThrows(IllegalArgumentException.class, () -> Version.parse("1.2.3-beta"));
    }

    @Test
    void toStringLiefertDieSpanne() {
        assertTrue(Versionsspanne.parse(" >=0.1.0 ").toString().equals(">=0.1.0"));
        assertTrue(Version.parse(" 1.2.3 ").toString().equals("1.2.3"));
    }
}
