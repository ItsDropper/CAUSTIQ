package dev.itsdropper.caustiq;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/** Pure, testable operations for pack-scoped option overrides in Caustiq's properties map. */
final class ShaderPackOptionOverrides {
    private static final String PREFIX = "option.";

    private ShaderPackOptionOverrides() { }

    static String get(Map<String, String> options, String packId, String name, String fallback) {
        return options.getOrDefault(key(packId, name), fallback);
    }

    static void set(Map<String, String> options, String packId, String name, String value) {
        options.put(key(packId, name), Objects.requireNonNull(value, "value"));
    }

    static boolean contains(Map<String, String> options, String packId, String name) {
        return options.containsKey(key(packId, name));
    }

    static Map<String, String> forPack(Map<String, String> options, String packId) {
        String prefix = PREFIX + safeKey(packId) + ".";
        Map<String, String> result = new LinkedHashMap<>();
        options.forEach((key, value) -> {
            if (key.startsWith(prefix)) result.put(key.substring(prefix.length()), value);
        });
        return Map.copyOf(result);
    }

    /**
     * Removes an override only when the caller's persistence operation succeeds.
     * A failed or throwing persistence operation restores the original in-memory value.
     */
    static boolean reset(
            Map<String, String> options,
            String packId,
            String name,
            BooleanSupplier persist
    ) {
        Objects.requireNonNull(persist, "persist");
        String key = key(packId, name);
        if (!options.containsKey(key)) return false;

        String previous = options.remove(key);
        try {
            if (persist.getAsBoolean()) return true;
        } catch (RuntimeException failure) {
            options.put(key, previous);
            throw failure;
        }

        options.put(key, previous);
        return false;
    }

    private static String key(String packId, String name) {
        return PREFIX + safeKey(packId) + "." + safeKey(name);
    }

    private static String safeKey(String value) {
        if (value == null || !value.matches("[A-Za-z0-9_.-]{1,128}")) {
            throw new IllegalArgumentException("Invalid Caustiq configuration key");
        }
        return value;
    }
}
