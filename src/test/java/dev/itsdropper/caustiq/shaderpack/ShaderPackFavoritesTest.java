package dev.itsdropper.caustiq.shaderpack;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShaderPackFavoritesTest {
    private static String key(int index) {
        return "pack-" + String.format(java.util.Locale.ROOT, "%032x", index);
    }

    @Test
    void parsesValidUniqueKeysAndIgnoresMalformedEntries() {
        assertEquals(Set.of(key(1), key(2)),
                ShaderPackFavorites.parse(key(1) + ",../outside," + key(2) + "," + key(1) + ","));
    }

    @Test
    void parseStopsAtTheConfiguredFavoriteLimit() {
        String serialized = IntStream.range(0, ShaderPackFavorites.MAX_FAVORITES + 10)
                .mapToObj(ShaderPackFavoritesTest::key)
                .collect(java.util.stream.Collectors.joining(","));
        assertEquals(ShaderPackFavorites.MAX_FAVORITES, ShaderPackFavorites.parse(serialized).size());
    }

    @Test
    void missingLegacyPropertyAndRoundTripsAreHandled() {
        assertTrue(ShaderPackFavorites.parse(null).isEmpty());
        Set<String> favorites = Set.of(key(2), key(7), key(11));
        assertEquals(favorites, ShaderPackFavorites.parse(ShaderPackFavorites.serialize(favorites)));
    }

    @Test
    void serializesKeysInStableSortedOrder() {
        assertEquals(key(1) + "," + key(2),
                ShaderPackFavorites.serialize(new LinkedHashSet<>(Set.of(key(2), key(1)))));
    }

    @Test
    void togglesAndPersistsAdditionsAndRemovals() {
        Set<String> favorites = new LinkedHashSet<>();
        AtomicInteger saves = new AtomicInteger();

        assertEquals(ShaderPackFavorites.ToggleResult.ADDED,
                ShaderPackFavorites.toggle(favorites, key(1), () -> { saves.incrementAndGet(); return true; }));
        assertTrue(favorites.contains(key(1)));
        assertEquals(ShaderPackFavorites.ToggleResult.REMOVED,
                ShaderPackFavorites.toggle(favorites, key(1), () -> { saves.incrementAndGet(); return true; }));
        assertFalse(favorites.contains(key(1)));
        assertEquals(2, saves.get());
    }

    @Test
    void findsAndRemovesOnlyFavoritesMissingFromTheInstalledScan() {
        Set<String> favorites = new LinkedHashSet<>(Set.of(key(1), key(2), key(3)));
        Set<String> installed = Set.of(key(2), key(3), key(4));
        assertEquals(Set.of(key(1)), ShaderPackFavorites.missing(favorites, installed));

        ShaderPackFavorites.PruneResult result =
                ShaderPackFavorites.removeMissing(favorites, installed, () -> true);
        assertEquals(new ShaderPackFavorites.PruneResult(1, false), result);
        assertEquals(Set.of(key(2), key(3)), favorites);
    }

    @Test
    void cleanupDoesNotWriteWhenEveryFavoriteIsInstalled() {
        Set<String> favorites = new LinkedHashSet<>(Set.of(key(1), key(2)));
        AtomicInteger saves = new AtomicInteger();
        assertEquals(new ShaderPackFavorites.PruneResult(0, false),
                ShaderPackFavorites.removeMissing(favorites, Set.of(key(1), key(2)),
                        () -> { saves.incrementAndGet(); return true; }));
        assertEquals(0, saves.get());
        assertEquals(Set.of(key(1), key(2)), favorites);
    }

    @Test
    void cleanupRollsBackCompletelyWhenSavingFailsOrThrows() {
        Set<String> original = new LinkedHashSet<>(Set.of(key(1), key(2)));
        Set<String> favorites = new LinkedHashSet<>(original);
        assertEquals(new ShaderPackFavorites.PruneResult(0, true),
                ShaderPackFavorites.removeMissing(favorites, Set.of(key(2)), () -> false));
        assertEquals(original, favorites);
        assertEquals(new ShaderPackFavorites.PruneResult(0, true),
                ShaderPackFavorites.removeMissing(favorites, Set.of(key(2)), () -> {
                    throw new IllegalStateException("disk unavailable");
                }));
        assertEquals(original, favorites);
    }

    @Test
    void missingFavoritesAreComputedWithoutMutatingEitherInput() {
        Set<String> favorites = new LinkedHashSet<>(Set.of(key(1), key(2)));
        Set<String> installed = Set.of(key(2));
        assertEquals(Set.of(key(1)), ShaderPackFavorites.missing(favorites, installed));
        assertEquals(Set.of(key(1), key(2)), favorites);
        assertEquals(Set.of(key(2)), installed);
    }

    @Test
    void restoresTheOriginalSetWhenSavingFailsForEitherDirection() {
        Set<String> favorites = new LinkedHashSet<>(Set.of(key(1)));

        assertEquals(ShaderPackFavorites.ToggleResult.SAVE_FAILED,
                ShaderPackFavorites.toggle(favorites, key(2), () -> false));
        assertEquals(Set.of(key(1)), favorites);

        assertEquals(ShaderPackFavorites.ToggleResult.SAVE_FAILED,
                ShaderPackFavorites.toggle(favorites, key(1), () -> false));
        assertEquals(Set.of(key(1)), favorites);
    }

    @Test
    void restoresTheOriginalSetWhenPersistenceThrows() {
        Set<String> favorites = new LinkedHashSet<>(Set.of(key(1)));
        assertThrows(IllegalStateException.class,
                () -> ShaderPackFavorites.toggle(favorites, key(2), () -> {
                    throw new IllegalStateException("disk unavailable");
                }));
        assertEquals(Set.of(key(1)), favorites);
    }

    @Test
    void refusesToExceedTheFavoriteLimitWithoutAttemptingPersistence() {
        Set<String> favorites = IntStream.range(0, ShaderPackFavorites.MAX_FAVORITES)
                .mapToObj(ShaderPackFavoritesTest::key)
                .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
        AtomicInteger saves = new AtomicInteger();

        assertEquals(ShaderPackFavorites.ToggleResult.LIMIT_REACHED,
                ShaderPackFavorites.toggle(favorites, key(ShaderPackFavorites.MAX_FAVORITES + 1),
                        () -> { saves.incrementAndGet(); return true; }));
        assertEquals(ShaderPackFavorites.MAX_FAVORITES, favorites.size());
        assertEquals(0, saves.get());
    }

    @Test
    void rejectsMalformedFavoriteKeysAndOversizedSerializedSets() {
        assertThrows(IllegalArgumentException.class,
                () -> ShaderPackFavorites.toggle(new LinkedHashSet<>(), "../outside", () -> true));
        Set<String> tooMany = IntStream.range(0, ShaderPackFavorites.MAX_FAVORITES + 1)
                .mapToObj(ShaderPackFavoritesTest::key)
                .collect(java.util.stream.Collectors.toSet());
        assertThrows(IllegalArgumentException.class, () -> ShaderPackFavorites.serialize(tooMany));
    }
}
