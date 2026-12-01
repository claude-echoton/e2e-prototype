package com.echoton.basis.testpackage;

import com.echoton.basis.run.RunLogRepository.OpenHandler;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Checks whether a package still contains the undo handlers that open run logs reference. */
public final class UndoHandlerCheck {

    private UndoHandlerCheck() {
    }

    /** One warning per missing handler, in input order. */
    public static List<String> warnings(Path testPackage, List<OpenHandler> openEntries) {
        Path base = testPackage.toAbsolutePath().normalize();
        return openEntries.stream()
                .filter(o -> !present(base, o.handler()))
                .map(o -> "Undo-Handler '" + o.handler() + "' fehlt im Paket, " + o.entries()
                        + (o.entries() == 1 ? " offener Eintrag" : " offene Einträge") + " in " + o.runs()
                        + (o.runs() == 1 ? " Lauf" : " Läufen") + " lassen sich nicht zurückbauen")
                .toList();
    }

    private static boolean present(Path base, String handler) {
        Path file = base.resolve(handler).normalize();
        return file.startsWith(base) && Files.isRegularFile(file);
    }
}
