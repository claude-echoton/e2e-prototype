package com.echoton.basis.paket;

import com.echoton.basis.lauf.ProtokollRepository.OffenerHandler;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Prüft, ob ein Paket die Undo-Handler noch enthält, die offene Protokolle referenzieren. */
public final class UndoHandlerPruefung {

    private UndoHandlerPruefung() {
    }

    /** Eine Warnung je fehlendem Handler, in der Reihenfolge der Eingabe. */
    public static List<String> warnungen(Path paket, List<OffenerHandler> offene) {
        Path basis = paket.toAbsolutePath().normalize();
        return offene.stream()
                .filter(o -> !vorhanden(basis, o.handler()))
                .map(o -> "Undo-Handler '" + o.handler() + "' fehlt im Paket, " + o.eintraege()
                        + (o.eintraege() == 1 ? " offener Eintrag" : " offene Einträge") + " in " + o.laeufe()
                        + (o.laeufe() == 1 ? " Lauf" : " Läufen") + " lassen sich nicht zurückbauen")
                .toList();
    }

    private static boolean vorhanden(Path basis, String handler) {
        Path datei = basis.resolve(handler).normalize();
        return datei.startsWith(basis) && Files.isRegularFile(datei);
    }
}
