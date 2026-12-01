package com.echoton.basis.paket;

/** Das Testpaket ist ungültig oder unvollständig. Die Meldung ist für den Betreiber gedacht. */
public class PaketFehler extends RuntimeException {

    public PaketFehler(String message) {
        super(message);
    }

    public PaketFehler(String message, Throwable cause) {
        super(message, cause);
    }
}
