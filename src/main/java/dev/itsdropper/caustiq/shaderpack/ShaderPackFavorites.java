package dev.itsdropper.caustiq.shaderpack;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;

/** Bounded, deterministic favorite-key storage for the local shader-pack browser. */
public final class ShaderPackFavorites {
    public static final int MAX_FAVORITES = 512;
    private static final Pattern FAVORITE_KEY = Pattern.compile("pack-[0-9a-f]{32}");

    private ShaderPackFavorites() { }

    public static boolean isValidKey(String key) {
        return key != null && FAVORITE_KEY.matcher(key).matches();
    }

    /** Parses the optional comma-separated property, ignoring malformed and duplicate entries. */
    public static Set<String> parse(String serialized) {
        Set<String> favorites = new LinkedHashSet<>();
        if (serialized == null || serialized.isBlank()) return favorites;

        int start = 0;
        while (start <= serialized.length() && favorites.size() < MAX_FAVORITES) {
            int end = serialized.indexOf(',', start);
            if (end < 0) end = serialized.length();
            String candidate = serialized.substring(start, end).trim();
            if (isValidKey(candidate)) favorites.add(candidate);
            if (end == serialized.length()) break;
            start = end + 1;
        }
        return favorites;
    }

    /** Serializes keys in stable order so config diffs remain deterministic. */
    public static String serialize(Collection<String> favorites) {
        Objects.requireNonNull(favorites, "favorites");
        if (favorites.size() > MAX_FAVORITES) {
            throw new IllegalArgumentException("Too many shader-pack favorites");
        }
        Set<String> sorted = new TreeSet<>();
        for (String key : favorites) {
            if (!isValidKey(key)) throw new IllegalArgumentException("Invalid shader-pack favorite key");
            sorted.add(key);
        }
        return String.join(",", sorted);
    }

    /**
     * Toggles a favorite only when persistence succeeds. The original set is restored
     * when the persistence callback returns false or throws.
     */
    public static ToggleResult toggle(
            Set<String> favorites,
            String key,
            BooleanSupplier persist
    ) {
        Objects.requireNonNull(favorites, "favorites");
        Objects.requireNonNull(persist, "persist");
        if (!isValidKey(key)) throw new IllegalArgumentException("Invalid shader-pack favorite key");

        boolean added;
        if (favorites.remove(key)) {
            added = false;
        } else {
            if (favorites.size() >= MAX_FAVORITES) return ToggleResult.LIMIT_REACHED;
            favorites.add(key);
            added = true;
        }

        try {
            if (persist.getAsBoolean()) return added ? ToggleResult.ADDED : ToggleResult.REMOVED;
        } catch (RuntimeException failure) {
            restore(favorites, key, added);
            throw failure;
        }

        restore(favorites, key, added);
        return ToggleResult.SAVE_FAILED;
    }

    private static void restore(Set<String> favorites, String key, boolean added) {
        if (added) favorites.remove(key);
        else favorites.add(key);
    }

    public enum ToggleResult {
        ADDED,
        REMOVED,
        LIMIT_REACHED,
        SAVE_FAILED
    }
}
