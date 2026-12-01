package dev.itsdropper.caustiq.gui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShaderPackOptionRowLayoutTest {
    @Test
    void keepsBothControlsInsideTheScreenWithoutOverlapAcrossCommonWidths() {
        for (int width = 160; width <= 1920; width++) {
            ShaderPackOptionRowLayout layout = ShaderPackOptionRowLayout.forScreenWidth(width);

            assertTrue(layout.left() >= 0, "negative left edge at width " + width);
            assertTrue(layout.controlWidth() >= 0, "negative control width at " + width);
            assertTrue(layout.gap() >= 0, "negative gap at " + width);
            assertTrue(layout.resetWidth() > 0, "missing reset control at " + width);
            assertTrue(layout.controlX() + layout.controlWidth() <= layout.resetX(),
                    "option and reset controls overlap at width " + width);
            assertTrue(layout.resetX() + layout.resetWidth() <= width,
                    "reset control exceeds screen width " + width);
            assertTrue(layout.rowWidth() <= width, "row exceeds screen width " + width);
        }
    }

    @Test
    void rejectsNonPositiveScreenWidths() {
        assertThrows(IllegalArgumentException.class,
                () -> ShaderPackOptionRowLayout.forScreenWidth(0));
        assertThrows(IllegalArgumentException.class,
                () -> ShaderPackOptionRowLayout.forScreenWidth(-1));
    }
}
