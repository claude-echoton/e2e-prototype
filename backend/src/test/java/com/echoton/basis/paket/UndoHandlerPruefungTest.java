package com.echoton.basis.paket;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.echoton.basis.lauf.ProtokollRepository.OffenerHandler;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Modul-Seam-Test: Welche von offenen Protokollen referenzierten Handler fehlen im Paket. */
class UndoHandlerPruefungTest {

    @TempDir
    Path paket;

    @Test
    void vorhandeneHandlerWarnenNicht() throws IOException {
        Files.createDirectories(paket.resolve("undo"));
        Files.writeString(paket.resolve("undo/antrag.ts"), "export {}");

        assertTrue(UndoHandlerPruefung.warnungen(paket, List.of(new OffenerHandler("undo/antrag.ts", 2, 1))).isEmpty());
    }

    @Test
    void entfernterOderUmbenannterHandlerWarnt() throws IOException {
        Files.createDirectories(paket.resolve("undo"));
        Files.writeString(paket.resolve("undo/neu.ts"), "export {}");

        List<String> warnungen = UndoHandlerPruefung.warnungen(paket,
                List.of(new OffenerHandler("undo/alt.ts", 3, 2), new OffenerHandler("undo/neu.ts", 1, 1)));

        assertEquals(1, warnungen.size());
        assertEquals("Undo-Handler 'undo/alt.ts' fehlt im Paket, 3 offene Einträge in 2 Läufen lassen sich nicht zurückbauen",
                warnungen.get(0));
    }

    @Test
    void einzahlWirdSprachlichRichtig() {
        assertEquals("Undo-Handler 'x.ts' fehlt im Paket, 1 offener Eintrag in 1 Lauf lassen sich nicht zurückbauen",
                UndoHandlerPruefung.warnungen(paket, List.of(new OffenerHandler("x.ts", 1, 1))).get(0));
    }

    @Test
    void verzeichnisUndPfadAusserhalbDesPaketsZaehlenAlsFehlend() throws IOException {
        Files.createDirectories(paket.resolve("undo"));

        List<String> warnungen = UndoHandlerPruefung.warnungen(paket,
                List.of(new OffenerHandler("undo", 1, 1), new OffenerHandler("../geheim.ts", 1, 1)));

        assertEquals(2, warnungen.size());
    }

    @Test
    void keineOffenenEintraegeKeineWarnung() {
        assertTrue(UndoHandlerPruefung.warnungen(paket, List.of()).isEmpty());
    }
}
