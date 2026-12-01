package com.echoton.basis.paket;

import java.util.List;

/**
 * Was die Umgebung für ein Szenario bieten muss: Personas und Stammdaten (Namen, die die Konfiguration der Instanz
 * bestätigt) und ob der Zugang zur Kunden-DB nötig ist.
 */
public record Voraussetzungen(List<String> personas, List<String> stammdaten, boolean datenbank) {

    public static final Voraussetzungen KEINE = new Voraussetzungen(List.of(), List.of(), false);
}
