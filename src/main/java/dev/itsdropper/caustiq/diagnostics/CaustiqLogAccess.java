package dev.itsdropper.caustiq.diagnostics;

import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Objects;

/** Resolves and validates the one trusted Minecraft session log CAUSTIQ can open. */
public final class CaustiqLogAccess {
    private CaustiqLogAccess() { }

    public static Path latestLog(Path gameDirectory) {
        return Objects.requireNonNull(gameDirectory, "gameDirectory")
                .resolve("logs")
                .resolve("latest.log")
                .normalize();
    }

    /** Rejects missing files, directories, and symbolic-link replacements. */
    public static boolean isAvailable(Path logFile) {
        if (logFile == null) return false;
        try {
            return Files.isRegularFile(logFile, LinkOption.NOFOLLOW_LINKS)
                    && Files.isReadable(logFile);
        } catch (SecurityException exception) {
            return false;
        }
    }
}
