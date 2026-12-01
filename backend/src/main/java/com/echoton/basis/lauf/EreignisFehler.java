package com.echoton.basis.lauf;

/** Eine Zeile oder ein Body verletzt das Ereignis-Format der Schnittstelle. */
public class EreignisFehler extends RuntimeException {
    public EreignisFehler(String message) {
        super(message);
    }
}
