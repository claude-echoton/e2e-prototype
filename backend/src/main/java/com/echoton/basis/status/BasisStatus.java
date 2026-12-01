package com.echoton.basis.status;

import jakarta.enterprise.context.ApplicationScoped;

/** Status der Basis. */
@ApplicationScoped
public class BasisStatus {

    public static final String PLATZHALTER = "platzhalter";

    public StatusAntwort aktuell() {
        return new StatusAntwort(PLATZHALTER);
    }

    public record StatusAntwort(String status) {
    }
}
