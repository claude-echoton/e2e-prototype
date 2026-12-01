package com.echoton.basis.paket;

import com.echoton.basis.konfiguration.Konfiguration;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Prüft die im Manifest deklarierten Voraussetzungen eines Szenarios gegen die Konfiguration der Instanz. */
@ApplicationScoped
public class Voraussetzungspruefung {

    @Inject
    Konfiguration konfiguration;

    /** Grund, warum das Szenario in dieser Instanz nicht startbar ist, leer wenn verfügbar. */
    public Optional<String> nichtVerfuegbar(Szenario szenario) {
        return nichtVerfuegbar(szenario.voraussetzungen(), konfiguration);
    }

    /** Fehlende Personas und Stammdaten als lesbare Liste, leer wenn alles da ist. */
    public List<String> fehlend(Szenario szenario) {
        return fehlend(szenario.voraussetzungen(), konfiguration);
    }

    public static Optional<String> nichtVerfuegbar(Voraussetzungen voraussetzungen, Konfiguration konfiguration) {
        return voraussetzungen.datenbank() && !konfiguration.datenbankZugang()
                ? Optional.of("Kein Zugang zur Kunden-DB konfiguriert")
                : Optional.empty();
    }

    public static List<String> fehlend(Voraussetzungen voraussetzungen, Konfiguration konfiguration) {
        List<String> fehlend = new ArrayList<>();
        for (String persona : voraussetzungen.personas()) {
            if (konfiguration.personas().stream().noneMatch(p -> p.name().equals(persona))) {
                fehlend.add("Persona '" + persona + "' ist nicht konfiguriert");
            }
        }
        for (String stammdatum : voraussetzungen.stammdaten()) {
            if (!konfiguration.stammdaten().contains(stammdatum)) {
                fehlend.add("Stammdatum '" + stammdatum + "' ist nicht bestätigt");
            }
        }
        return List.copyOf(fehlend);
    }
}
