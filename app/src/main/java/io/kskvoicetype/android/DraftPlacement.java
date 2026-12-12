package io.kskvoicetype.android;

record DraftPlacement(int x, int y, int width, int height) {
    static int width(int left, int right, int buttonX, int buttonWidth, int gap,
                     int preferredWidth) {
        // Отступ gap и от кнопки, и от края экрана.
        int leftSpace = buttonX - left - 2 * gap;
        int rightSpace = right - buttonX - buttonWidth - 2 * gap;
        return Math.max(0, Math.min(preferredWidth, Math.max(leftSpace, rightSpace)));
    }

    static DraftPlacement beside(int left, int top, int right, int bottom,
                                 int buttonX, int buttonY, int buttonWidth, int buttonHeight,
                                 int gap, int width, int desiredHeight) {
        int leftSpace = buttonX - left - gap;
        int rightSpace = right - buttonX - buttonWidth - gap;
        int x = rightSpace >= leftSpace ? buttonX + buttonWidth + gap : buttonX - gap - width;
        int height = Math.max(0, Math.min(desiredHeight, bottom - top));
        int y = clamp(buttonY + (buttonHeight - height) / 2, top, bottom - height);
        return new DraftPlacement(x, y, width, height);
    }

    static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(value, max));
    }
}
