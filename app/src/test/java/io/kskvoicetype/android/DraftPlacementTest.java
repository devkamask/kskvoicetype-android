package io.kskvoicetype.android;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public final class DraftPlacementTest {
    @Test
    public void staysBesideButtonAboveKeyboard() {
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
        assertEquals(new DraftPlacement(76, 24, 280, 100), leftButton);
        width = DraftPlacement.width(left, right, rightX, buttonSize, gap, 280);
        var rightButton = DraftPlacement.beside(left, top, right, keyboardTop,
                rightX, 405, buttonSize, buttonSize, gap, width, 100);
        assertEquals(new DraftPlacement(44, 360, 280, 100), rightButton);
        width = DraftPlacement.width(left, 168, 63, buttonSize, gap, 280);
        assertEquals(47, width);
    }
}
