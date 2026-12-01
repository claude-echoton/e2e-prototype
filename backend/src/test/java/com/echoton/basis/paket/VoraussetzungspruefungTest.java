package com.echoton.basis.paket;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.echoton.basis.konfiguration.Konfiguration;
import java.net.URI;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Modul-Seam-Test am Voraussetzungs-Check. */
class VoraussetzungspruefungTest {

    private static Konfiguration konfiguration(List<String> personen, List<String> masterData, boolean db) {
        return new Konfiguration(URI.create("https://app.example"), URI.create("https://idp.example"), List.of(), null,
                personen.stream().map(n -> new Konfiguration.Persona(n, "Rolle", n, "geheim")).toList(), 30, 10,
                false, true, null, masterData, db);
    }

    @Test
    void ohneVoraussetzungenFehltNichts() {
        Konfiguration k = konfiguration(List.of(), List.of(), false);

        assertTrue(Voraussetzungspruefung.fehlend(Voraussetzungen.KEINE, k).isEmpty());
        assertEquals(Optional.empty(), Voraussetzungspruefung.nichtVerfuegbar(Voraussetzungen.KEINE, k));
    }

    @Test
    void erfuellteVoraussetzungenMelden() {
        Konfiguration k = konfiguration(List.of("antragsteller"), List.of("kundenstamm"), true);
        Voraussetzungen v = new Voraussetzungen(List.of("antragsteller"), List.of("kundenstamm"), true);

        assertTrue(Voraussetzungspruefung.fehlend(v, k).isEmpty());
        assertEquals(Optional.empty(), Voraussetzungspruefung.nichtVerfuegbar(v, k));
    }

    @Test
    void fehlendePersonaUndStammdatumWerdenBenannt() {
        Konfiguration k = konfiguration(List.of("antragsteller"), List.of("kundenstamm"), false);
        Voraussetzungen v = new Voraussetzungen(List.of("antragsteller", "sachbearbeiter"),
                List.of("kundenstamm", "mandant"), false);

        assertEquals(List.of("Persona 'sachbearbeiter' ist nicht konfiguriert",
                "Stammdatum 'mandant' ist nicht bestätigt"), Voraussetzungspruefung.fehlend(v, k));
    }

    @Test
    void dbVoraussetzungOhneZugangMachtDasSzenarioNichtVerfuegbar() {
        Voraussetzungen v = new Voraussetzungen(List.of(), List.of(), true);

        assertEquals(Optional.of("Kein Zugang zur Kunden-DB konfiguriert"),
                Voraussetzungspruefung.nichtVerfuegbar(v, konfiguration(List.of(), List.of(), false)));
        assertEquals(Optional.empty(), Voraussetzungspruefung.nichtVerfuegbar(v, konfiguration(List.of(), List.of(), true)));
    }
}
