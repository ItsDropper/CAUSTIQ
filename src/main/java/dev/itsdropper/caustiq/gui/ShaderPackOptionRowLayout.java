package dev.itsdropper.caustiq.gui;

/** Responsive geometry for a shader option control and its adjacent Reset action. */
public record ShaderPackOptionRowLayout(int left, int controlWidth, int gap, int resetWidth) {
    public static ShaderPackOptionRowLayout forScreenWidth(int screenWidth) {
        if (screenWidth <= 0) {
            throw new IllegalArgumentException("Screen width must be positive");
        }

        int rowWidth = Math.min(310, Math.max(1, screenWidth - 16));
        int resetWidth = Math.min(rowWidth, Math.min(64, Math.max(48, rowWidth / 5)));
        int gap = Math.min(5, Math.max(0, rowWidth - resetWidth));
        int controlWidth = rowWidth - resetWidth - gap;
        return new ShaderPackOptionRowLayout((screenWidth - rowWidth) / 2,
                controlWidth, gap, resetWidth);
    }

    public int controlX() {
        return left;
    }

    public int resetX() {
        return left + controlWidth + gap;
    }

    public int rowWidth() {
        return controlWidth + gap + resetWidth;
    }
}
