package dev.itsdropper.caustiq.diagnostics;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CaustiqLogAccessTest {
    @TempDir
    Path gameDirectory;

    @Test
    void resolvesOnlyTheMinecraftLatestSessionLog() {
        assertEquals(gameDirectory.resolve("logs/latest.log"),
                CaustiqLogAccess.latestLog(gameDirectory));
    }

    @Test
    void reportsMissingAndDirectoryTargetsAsUnavailable() throws IOException {
        Path log = CaustiqLogAccess.latestLog(gameDirectory);
        assertFalse(CaustiqLogAccess.isAvailable(log));

        Files.createDirectories(log);
        assertFalse(CaustiqLogAccess.isAvailable(log),
                "A directory named latest.log must not be opened as a log file.");
    }

    @Test
    void acceptsAReadableRegularLatestLog() throws IOException {
        Path log = CaustiqLogAccess.latestLog(gameDirectory);
        Files.createDirectories(log.getParent());
        Files.writeString(log, "Minecraft session log");

        assertTrue(CaustiqLogAccess.isAvailable(log));
    }

    @Test
    void rejectsSymbolicLinkReplacementOfTheLatestLog() throws IOException {
        Path log = CaustiqLogAccess.latestLog(gameDirectory);
        Path target = gameDirectory.resolve("other.txt");
        Files.createDirectories(log.getParent());
        Files.writeString(target, "not the session log");
        try {
            Files.createSymbolicLink(log, target);
        } catch (IOException | UnsupportedOperationException | SecurityException exception) {
            Assumptions.assumeTrue(false, "Symbolic links are unavailable in this test environment.");
        }

        assertFalse(CaustiqLogAccess.isAvailable(log));
    }
}
