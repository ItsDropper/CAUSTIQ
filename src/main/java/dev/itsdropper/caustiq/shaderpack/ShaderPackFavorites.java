package dev.itsdropper.caustiq.shaderpack;

import java.util.Collection;
import java.util.HashSet;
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

    /** Returns saved favorite keys that are not present in the latest completed scan. */
    public static Set<String> missing(Collection<String> favorites, Collection<String> installedKeys) {
        Objects.requireNonNull(favorites, "favorites");
        Objects.requireNonNull(installedKeys, "installedKeys");
        Set<String> installed = new HashSet<>(installedKeys);
        Set<String> missing = new TreeSet<>();
        for (String key : favorites) {
            if (isValidKey(key) && !installed.contains(key)) missing.add(key);
        }
        return Set.copyOf(missing);
    }

    /**
     * Removes favorites absent from a completed scan. A failed write restores the exact
     * previous set, including insertion order, so the UI can safely offer a retry.
     */
    public static PruneResult removeMissing(
            Set<String> favorites,
            Collection<String> installedKeys,
            BooleanSupplier persist
    ) {
        Objects.requireNonNull(favorites, "favorites");
        Objects.requireNonNull(persist, "persist");
        Set<String> missing = missing(favorites, installedKeys);
        if (missing.isEmpty()) return new PruneResult(0, false);

        Set<String> original = new LinkedHashSet<>(favorites);
        favorites.removeAll(missing);
        try {
            if (persist.getAsBoolean()) return new PruneResult(missing.size(), false);
        } catch (RuntimeException failure) {
            favorites.clear();
            favorites.addAll(original);
            return new PruneResult(0, true);
        }
        favorites.clear();
        favorites.addAll(original);
        return new PruneResult(0, true);
    }

    public record PruneResult(int removed, boolean saveFailed) {
        public PruneResult {
            if (removed < 0 || (removed > 0 && saveFailed)) {
                throw new IllegalArgumentException("Invalid favorite cleanup result");
            }
        }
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
