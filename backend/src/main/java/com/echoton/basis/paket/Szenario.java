package com.echoton.basis.paket;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.util.List;

/**
 * Ein Szenario des Testpakets mit Hierarchiepfad (Bereich, Feature, Szenario), Tags und Szenariotext.
 * {@code spec} ist der Pfad der Playwright-Datei relativ zum Paket, {@code null} wenn das Manifest keinen Code nennt.
 * {@code reversibilitaet} ist ohne Angabe im Manifest {@code NICHT_MOEGLICH}, {@code voraussetzungen} ohne Angabe leer.
 * {@code zeitlimitMinuten} überschreibt das Zeitlimit der Instanz, {@code null} heißt: Default der Instanz.
 */
public record Szenario(String id, String titel, List<String> pfad, List<String> tags, String text,
        @JsonIgnore String spec, @JsonIgnore Integer zeitlimitMinuten, boolean datenModus, Reversibilitaet reversibilitaet,
        Voraussetzungen voraussetzungen) {
}
