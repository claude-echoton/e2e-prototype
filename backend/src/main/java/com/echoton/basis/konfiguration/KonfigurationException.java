package com.echoton.basis.konfiguration;

import java.util.List;

/** Die Konfiguration fehlt oder ist ungültig. Die Meldung listet alle Verstöße. */
public class KonfigurationException extends RuntimeException {

    private final List<String> fehler;

    public KonfigurationException(List<String> fehler) {
        super("Ungültige Konfiguration:\n- " + String.join("\n- ", fehler));
        this.fehler = List.copyOf(fehler);
    }

    public List<String> fehler() {
        return fehler;
    }
}
