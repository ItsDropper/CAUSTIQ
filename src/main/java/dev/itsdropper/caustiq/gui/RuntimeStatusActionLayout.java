package dev.itsdropper.caustiq.gui;

/** Responsive four-action layout for the runtime status screen. */
record RuntimeStatusActionLayout(
        int columns,
        int rows,
        int buttonWidth,
        int gap,
        int left
) {
    static RuntimeStatusActionLayout forScreenWidth(int screenWidth) {
        int safeWidth = Math.max(1, screenWidth);
        int columns = safeWidth >= 423 ? 4 : safeWidth >= 213 ? 2 : 1;
        int rows = (4 + columns - 1) / columns;
        int gap = 5;
        int availableWidth = Math.max(1, safeWidth - 8 - gap * (columns - 1));
        int buttonWidth = Math.max(1, Math.min(100, availableWidth / columns));
        int totalWidth = buttonWidth * columns + gap * (columns - 1);
        int left = Math.max(0, (safeWidth - totalWidth) / 2);
        return new RuntimeStatusActionLayout(columns, rows, buttonWidth, gap, left);
    }

    int x(int actionIndex) {
        checkIndex(actionIndex);
        return left + (actionIndex % columns) * (buttonWidth + gap);
    }

    int y(int actionIndex, int screenHeight) {
        checkIndex(actionIndex);
        int row = actionIndex / columns;
        return screenHeight - 28 - (rows - 1 - row) * 24;
    }

    int bottomInset() {
        return 44 + (rows - 1) * 24;
    }

    int scrollHintY(int screenHeight) {
        return screenHeight - bottomInset() + 4;
    }

    private static void checkIndex(int actionIndex) {
        if (actionIndex < 0 || actionIndex >= 4) {
            throw new IndexOutOfBoundsException("Runtime status action index must be between 0 and 3.");
        }
    }
}
