package com.echoton.basis.testpackage;

import com.echoton.basis.config.Config;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Checks the prerequisites declared in the manifest for a scenario against the instance's configuration. */
@ApplicationScoped
public class PrerequisiteCheck {

    @Inject
    Config config;

    /** Reason why the scenario cannot be started in this instance, empty if available. */
    public Optional<String> unavailableReason(Scenario scenario) {
        return unavailableReason(scenario.prerequisites(), config);
    }

    /** Missing personas and master data as a readable list, empty if everything is present. */
    public List<String> missing(Scenario scenario) {
        return missing(scenario.prerequisites(), config);
    }

    public static Optional<String> unavailableReason(Prerequisites prerequisites, Config config) {
        return prerequisites.database() && !config.databaseAccess()
                ? Optional.of("Kein Zugang zur Kunden-DB konfiguriert")
                : Optional.empty();
    }

    public static List<String> missing(Prerequisites prerequisites, Config config) {
        List<String> missing = new ArrayList<>();
        for (String persona : prerequisites.personas()) {
            if (config.personas().stream().noneMatch(p -> p.name().equals(persona))) {
                missing.add("Persona '" + persona + "' ist nicht konfiguriert");
            }
        }
        for (String masterDataEntry : prerequisites.masterData()) {
            if (!config.masterData().contains(masterDataEntry)) {
                missing.add("Stammdatum '" + masterDataEntry + "' ist nicht bestätigt");
            }
        }
        return List.copyOf(missing);
    }
}
