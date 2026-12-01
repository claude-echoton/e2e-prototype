package com.echoton.basis.testpackage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.echoton.basis.run.RunLogRepository.OpenHandler;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Module seam test: which handlers referenced by open run logs are missing from the package. */
class UndoHandlerCheckTest {

    @TempDir
    Path testPackage;

    @Test
    void presentHandlersDoNotWarn() throws IOException {
        Files.createDirectories(testPackage.resolve("undo"));
        Files.writeString(testPackage.resolve("undo/antrag.ts"), "export {}");

        assertTrue(UndoHandlerCheck.warnings(testPackage, List.of(new OpenHandler("undo/antrag.ts", 2, 1))).isEmpty());
    }

    @Test
    void removedOrRenamedHandlerWarns() throws IOException {
        Files.createDirectories(testPackage.resolve("undo"));
        Files.writeString(testPackage.resolve("undo/neu.ts"), "export {}");

        List<String> warnings = UndoHandlerCheck.warnings(testPackage,
                List.of(new OpenHandler("undo/old.ts", 3, 2), new OpenHandler("undo/neu.ts", 1, 1)));

        assertEquals(1, warnings.size());
        assertEquals("Undo-Handler 'undo/old.ts' fehlt im Paket, 3 offene Einträge in 2 Läufen lassen sich nicht zurückbauen",
                warnings.get(0));
    }

    @Test
    void singularIsLinguisticallyCorrect() {
        assertEquals("Undo-Handler 'x.ts' fehlt im Paket, 1 offener Eintrag in 1 Lauf lassen sich nicht zurückbauen",
                UndoHandlerCheck.warnings(testPackage, List.of(new OpenHandler("x.ts", 1, 1))).get(0));
    }

    @Test
    void directoryAndPathOutsidePackageCountAsMissing() throws IOException {
        Files.createDirectories(testPackage.resolve("undo"));

        List<String> warnings = UndoHandlerCheck.warnings(testPackage,
                List.of(new OpenHandler("undo", 1, 1), new OpenHandler("../s3cret.ts", 1, 1)));

        assertEquals(2, warnings.size());
    }

    @Test
    void noOpenEntriesNoWarning() {
        assertTrue(UndoHandlerCheck.warnings(testPackage, List.of()).isEmpty());
    }
}
