package com.echoton.basis.testpackage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.echoton.basis.config.Config;
import java.net.URI;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Module seam test at the prerequisite check. */
class PrerequisiteCheckTest {

    private static Config config(List<String> personaNames, List<String> masterData, boolean db) {
        return new Config(URI.create("https://app.example"), URI.create("https://idp.example"), List.of(), null,
                personaNames.stream().map(n -> new Config.Persona(n, "Role", n, "s3cret")).toList(), 30, 10,
                false, true, null, masterData, db);
    }

    @Test
    void withoutPrerequisitesNothingIsMissing() {
        Config k = config(List.of(), List.of(), false);

        assertTrue(PrerequisiteCheck.missing(Prerequisites.NONE, k).isEmpty());
        assertEquals(Optional.empty(), PrerequisiteCheck.unavailableReason(Prerequisites.NONE, k));
    }

    @Test
    void metPrerequisitesReportNothingMissing() {
        Config k = config(List.of("antragsteller"), List.of("kundenstamm"), true);
        Prerequisites v = new Prerequisites(List.of("antragsteller"), List.of("kundenstamm"), true);

        assertTrue(PrerequisiteCheck.missing(v, k).isEmpty());
        assertEquals(Optional.empty(), PrerequisiteCheck.unavailableReason(v, k));
    }

    @Test
    void missingPersonaAndMasterDataAreNamed() {
        Config k = config(List.of("antragsteller"), List.of("kundenstamm"), false);
        Prerequisites v = new Prerequisites(List.of("antragsteller", "sachbearbeiter"),
                List.of("kundenstamm", "mandant"), false);

        assertEquals(List.of("Persona 'sachbearbeiter' ist nicht konfiguriert",
                "Stammdatum 'mandant' ist nicht bestätigt"), PrerequisiteCheck.missing(v, k));
    }

    @Test
    void dbPrerequisiteWithoutAccessMakesScenarioUnavailable() {
        Prerequisites v = new Prerequisites(List.of(), List.of(), true);

        assertEquals(Optional.of("Kein Zugang zur Kunden-DB konfiguriert"),
                PrerequisiteCheck.unavailableReason(v, config(List.of(), List.of(), false)));
        assertEquals(Optional.empty(), PrerequisiteCheck.unavailableReason(v, config(List.of(), List.of(), true)));
    }
}
