package com.echoton.basis.testpackage;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.echoton.basis.testpackage.VersionRange.Version;
import org.junit.jupiter.api.Test;

class VersionRangeTest {

    private static boolean allowed(String range, String version) {
        return VersionRange.parse(range).allowed(Version.parse(version));
    }

    @Test
    void comparisonOperators() {
        assertTrue(allowed(">=0.1.0 <1.0.0", "0.1.0"));
        assertTrue(allowed(">=0.1.0 <1.0.0", "0.99.3"));
        assertFalse(allowed(">=0.1.0 <1.0.0", "0.0.9"));
        assertFalse(allowed(">=0.1.0 <1.0.0", "1.0.0"));
        assertTrue(allowed(">0.1.0", "0.1.1"));
        assertFalse(allowed(">0.1.0", "0.1.0"));
        assertTrue(allowed("<=1.2.3", "1.2.3"));
        assertFalse(allowed("<=1.2.3", "1.2.4"));
        assertTrue(allowed(">= 0.1.0, < 1.0.0", "0.5.0"));
    }

    @Test
    void exactVersion() {
        assertTrue(allowed("1.2.3", "1.2.3"));
        assertTrue(allowed("=1.2.3", "1.2.3"));
        assertFalse(allowed("1.2.3", "1.2.4"));
    }

    @Test
    void caretAndTilde() {
        assertTrue(allowed("^1.2.3", "1.9.0"));
        assertFalse(allowed("^1.2.3", "2.0.0"));
        assertFalse(allowed("^1.2.3", "1.2.2"));
        assertTrue(allowed("^0.1.0", "0.1.9"));
        assertFalse(allowed("^0.1.0", "0.2.0"));
        assertTrue(allowed("^0.0.3", "0.0.3"));
        assertFalse(allowed("^0.0.3", "0.0.4"));
        assertTrue(allowed("~1.2.3", "1.2.9"));
        assertFalse(allowed("~1.2.3", "1.3.0"));
    }

    @Test
    void alternatives() {
        assertTrue(allowed("^1.0.0 || ^3.0.0", "3.4.0"));
        assertFalse(allowed("^1.0.0 || ^3.0.0", "2.0.0"));
    }

    @Test
    void invalidRangesAreRejected() {
        for (String range : new String[] {"", "  ", "neu", "1.2", ">=1", "1.2.3.4", ">=1.0.0 foo", "1.0.0 ||", ">=1.0.0-beta",
                "99999999999.0.0"}) {
            assertThrows(IllegalArgumentException.class, () -> VersionRange.parse(range), "Range: " + range);
        }
        assertThrows(IllegalArgumentException.class, () -> VersionRange.parse(null));
    }

    @Test
    void invalidVersionsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> Version.parse("1.2"));
        assertThrows(IllegalArgumentException.class, () -> Version.parse(null));
        assertThrows(IllegalArgumentException.class, () -> Version.parse("1.2.3-beta"));
    }

    @Test
    void toStringDeliversTheRange() {
        assertTrue(VersionRange.parse(" >=0.1.0 ").toString().equals(">=0.1.0"));
        assertTrue(Version.parse(" 1.2.3 ").toString().equals("1.2.3"));
    }
}
