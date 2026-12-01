package dev.itsdropper.caustiq;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CaustiqConfigTest {
    @Test
    void advancesThroughEverySupportedCompileBudget() {
        for (int budget = CompileBudget.MIN; budget < CompileBudget.MAX; budget++) {
            assertEquals(budget + 1, CompileBudget.next(budget));
        }
    }

    @Test
    void wrapsMaximumCompileBudgetToMinimum() {
        assertEquals(CompileBudget.MIN, CompileBudget.next(CompileBudget.MAX));
    }

    @Test
    void recoversValuesBelowTheSupportedRange() {
        assertEquals(CompileBudget.MIN, CompileBudget.next(0));
        assertEquals(CompileBudget.MIN, CompileBudget.next(-1));
    }

    @Test
    void removesOnlyTheRequestedPackOptionOverride() {
        Map<String, String> options = new LinkedHashMap<>();
        options.put("option.lumina.quality", "HIGH");
        options.put("option.lumina.shadows", "ON");
        options.put("option.lumina-extra.quality", "LOW");

        assertEquals("HIGH", CaustiqConfig.removeOptionOverride(options, "lumina", "quality"));
        assertEquals(Map.of(
                "option.lumina.shadows", "ON",
                "option.lumina-extra.quality", "LOW"
        ), options);
    }

    @Test
    void reportsMissingOverridesWithoutChangingOtherOptions() {
        Map<String, String> options = new LinkedHashMap<>();
        options.put("option.lumina.quality", "HIGH");

        assertNull(CaustiqConfig.removeOptionOverride(options, "lumina", "shadows"));
        assertEquals(Map.of("option.lumina.quality", "HIGH"), options);
    }

    @Test
    void rejectsUnsafePackAndOptionNamesWhenResetting() {
        Map<String, String> options = new LinkedHashMap<>();
        assertThrows(IllegalArgumentException.class,
                () -> CaustiqConfig.removeOptionOverride(options, "../lumina", "quality"));
        assertThrows(IllegalArgumentException.class,
                () -> CaustiqConfig.removeOptionOverride(options, "lumina", "../quality"));
    }
}
