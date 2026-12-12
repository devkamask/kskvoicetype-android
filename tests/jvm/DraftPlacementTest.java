package io.kskvoicetype.android;

public final class DraftPlacementTest {
    public static void main(String[] args) {
        int left = 8;
        int top = 24;
        int right = 392;
        int keyboardTop = 460;
        int buttonSize = 56;
        int gap = 8;
        int leftX = 12;
        int rightX = 332;
        int width = DraftPlacement.width(left, right, leftX, buttonSize, gap, 280);
        var leftButton = DraftPlacement.beside(left, top, right, keyboardTop,
                leftX, 40, buttonSize, buttonSize, gap, width, 100);
        check(leftButton.equals(new DraftPlacement(76, 24, 280, 100)));
        width = DraftPlacement.width(left, right, rightX, buttonSize, gap, 280);
        var rightButton = DraftPlacement.beside(left, top, right, keyboardTop,
                rightX, 405, buttonSize, buttonSize, gap, width, 100);
        check(rightButton.equals(new DraftPlacement(44, 360, 280, 100)));
        width = DraftPlacement.width(left, 168, 63, buttonSize, gap, 280);
        check(width == 47);
        System.out.println("DraftPlacementTest: 3 checks passed");
    }

    private static void check(boolean condition) {
        if (!condition) {
            throw new AssertionError("Unexpected draft placement");
        }
    }
}
