package dev.itsdropper.caustiq;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShaderPackOptionOverridesTest {
    @Test
    void removesOnlyTheRequestedPackOptionOverride() {
        Map<String, String> options = new LinkedHashMap<>();
        ShaderPackOptionOverrides.set(options, "lumina", "quality", "HIGH");
        ShaderPackOptionOverrides.set(options, "lumina", "shadows", "ON");
        ShaderPackOptionOverrides.set(options, "lumina-extra", "quality", "LOW");

        assertTrue(ShaderPackOptionOverrides.reset(options, "lumina", "quality", () -> true));
        assertEquals(Map.of(
                "option.lumina.shadows", "ON",
                "option.lumina-extra.quality", "LOW"
        ), options);
    }

    @Test
    void restoresTheOverrideWhenPersistenceFails() {
        Map<String, String> options = new LinkedHashMap<>();
        ShaderPackOptionOverrides.set(options, "lumina", "quality", "HIGH");

        assertFalse(ShaderPackOptionOverrides.reset(options, "lumina", "quality", () -> false));
        assertEquals("HIGH", ShaderPackOptionOverrides.get(options, "lumina", "quality", "DEFAULT"));
        assertTrue(ShaderPackOptionOverrides.contains(options, "lumina", "quality"));
    }

    @Test
    void restoresTheOverrideAndRethrowsWhenPersistenceThrows() {
        Map<String, String> options = new LinkedHashMap<>();
        ShaderPackOptionOverrides.set(options, "lumina", "quality", "HIGH");

        assertThrows(IllegalStateException.class, () ->
                ShaderPackOptionOverrides.reset(options, "lumina", "quality", () -> {
                    throw new IllegalStateException("simulated write failure");
                }));
        assertEquals("HIGH", ShaderPackOptionOverrides.get(options, "lumina", "quality", "DEFAULT"));
    }

    @Test
    void doesNotCallPersistenceWhenNoOverrideExists() {
        Map<String, String> options = new LinkedHashMap<>();
        AtomicBoolean persisted = new AtomicBoolean();

        assertFalse(ShaderPackOptionOverrides.reset(options, "lumina", "quality", () -> {
            persisted.set(true);
            return true;
        }));
        assertFalse(persisted.get());
    }

    @Test
    void rejectsUnsafePackAndOptionNames() {
        Map<String, String> options = new LinkedHashMap<>();
        assertThrows(IllegalArgumentException.class,
                () -> ShaderPackOptionOverrides.reset(options, "../lumina", "quality", () -> true));
        assertThrows(IllegalArgumentException.class,
                () -> ShaderPackOptionOverrides.reset(options, "lumina", "../quality", () -> true));
    }
}
