package com.echoton.basis.paket;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.util.List;

/**
 * Ein Szenario des Testpakets mit Hierarchiepfad (Bereich, Feature, Szenario), Tags und Szenariotext.
 * {@code spec} ist der Pfad der Playwright-Datei relativ zum Paket, {@code null} wenn das Manifest keinen Code nennt.
 * {@code reversibility} ist ohne Angabe im Manifest {@code NICHT_MOEGLICH}, {@code prerequisites} ohne Angabe leer.
 * {@code timeLimitMinutes} überschreibt das Zeitlimit der Instanz, {@code null} heißt: Default der Instanz.
 * {@code status} ist der Freigabestand. {@code textHash} ist der Hash der Textversion, aus der der Code entstand
 * (Manifest, {@code null} wenn nicht geführt); weicht er vom Hash des Szenariotexts ab, ist der Code {@code outdated}.
 */
public record Szenario(String id, String title, List<String> path, List<String> tags, String text,
        @JsonIgnore String spec, @JsonIgnore Integer timeLimitMinutes, boolean dataMode, Reversibilitaet reversibility,
        Voraussetzungen prerequisites, Freigabe status, @JsonIgnore String textHash, boolean outdated) {
}
