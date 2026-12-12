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
        assertEquals(39, width);
    }

    @Test
    public void keepsGapFromScreenEdgeWhenSpaceIsShort() {
        int left = 0;
        int right = 400;
        int gap = 8;
        int buttonSize = 56;
        // Кнопка в четверти от правого края: слева места меньше 280.
        int buttonX = 250;
        int width = DraftPlacement.width(left, right, buttonX, buttonSize, gap, 280);
        var placement = DraftPlacement.beside(left, 0, right, 800,
                buttonX, 300, buttonSize, buttonSize, gap, width, 100);
        assertEquals(left + gap, placement.x());
        assertEquals(buttonX - gap, placement.x() + placement.width());
        // Зеркально: кнопка ближе к левому краю.
        buttonX = 94;
        width = DraftPlacement.width(left, right, buttonX, buttonSize, gap, 280);
        placement = DraftPlacement.beside(left, 0, right, 800,
                buttonX, 300, buttonSize, buttonSize, gap, width, 100);
        assertEquals(buttonX + buttonSize + gap, placement.x());
        assertEquals(right - gap, placement.x() + placement.width());
    }
}
