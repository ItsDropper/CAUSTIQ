package dev.itsdropper.caustiq.shaderpack;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Objects;
import java.util.UUID;

/** Immutable metadata for a structurally valid shader pack. */
public record ShaderPackDescriptor(
        String id,
        String displayName,
        Path source,
        String shaderRoot,
        ShaderPackSourceType sourceType,
        ShaderPackLayout layout,
        int shaderFileCount,
        int pipelineEntryPointCount,
        long declaredUncompressedBytes
) {
    public ShaderPackDescriptor {
        id = Objects.requireNonNull(id, "id");
        displayName = Objects.requireNonNull(displayName, "displayName");
        source = Objects.requireNonNull(source, "source").toAbsolutePath().normalize();
        shaderRoot = Objects.requireNonNull(shaderRoot, "shaderRoot");
        sourceType = Objects.requireNonNull(sourceType, "sourceType");
        layout = Objects.requireNonNull(layout, "layout");

        if (id.isBlank() || displayName.isBlank()) {
            throw new IllegalArgumentException("Pack identity and display name must not be blank");
        }
        if (shaderRoot.startsWith("/") || shaderRoot.contains("/") || shaderRoot.equals(".") || shaderRoot.equals("..")) {
            throw new IllegalArgumentException("Shader root must be empty or a single safe path segment");
        }
        if (shaderFileCount < 1 || pipelineEntryPointCount < 1 || declaredUncompressedBytes < 0) {
            throw new IllegalArgumentException("Shader-pack counts and sizes are invalid");
        }
    }

    /**
     * Stable local identity for favorites. The source basename keeps same-named folder
     * and ZIP entries distinct while allowing the shaderpacks directory itself to move.
     */
    public String favoriteKey() {
        String sourceName = source.getFileName() == null ? "" : source.getFileName().toString();
        String identity = id + "\0" + sourceType.name() + "\0" + sourceName;
        return "pack-" + UUID.nameUUIDFromBytes(identity.getBytes(StandardCharsets.UTF_8))
                .toString().replace("-", "");
    }
}
