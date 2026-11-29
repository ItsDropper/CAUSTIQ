package dev.itsdropper.caustiq.gui;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RuntimeStatusActionLayoutTest {
    @Test
    void keepsAllFourActionsInsideTheScreenWithoutOverlapAtCommonGuiWidths() {
        int screenHeight = 480;
        for (int screenWidth : List.of(160, 176, 212, 213, 320, 422, 423, 854, 1920)) {
            RuntimeStatusActionLayout layout = RuntimeStatusActionLayout.forScreenWidth(screenWidth);
            assertEquals(screenWidth >= 423 ? 4 : screenWidth >= 213 ? 2 : 1, layout.columns());

            for (int first = 0; first < 4; first++) {
                int firstX = layout.x(first);
                int firstY = layout.y(first, screenHeight);
                assertTrue(firstX >= 0);
                assertTrue(firstX + layout.buttonWidth() <= screenWidth);
                assertTrue(firstY >= 0);
                assertTrue(firstY + 20 <= screenHeight - 8);

                for (int second = first + 1; second < 4; second++) {
                    int secondX = layout.x(second);
                    int secondY = layout.y(second, screenHeight);
                    boolean overlaps = firstX < secondX + layout.buttonWidth()
                            && firstX + layout.buttonWidth() > secondX
                            && firstY < secondY + 20
                            && firstY + 20 > secondY;
                    assertFalse(overlaps, "Actions overlap at width " + screenWidth);
                }
            }

            assertTrue(layout.scrollHintY(screenHeight) + 10 <= layout.y(0, screenHeight));
        }
    }

    @Test
    void usesTwoRowsUntilFourFullWidthButtonsFit() {
        RuntimeStatusActionLayout compact = RuntimeStatusActionLayout.forScreenWidth(320);
        assertEquals(2, compact.rows());
        assertEquals(100, compact.buttonWidth());

        RuntimeStatusActionLayout wide = RuntimeStatusActionLayout.forScreenWidth(423);
        assertEquals(1, wide.rows());
        assertEquals(100, wide.buttonWidth());
    }
}
