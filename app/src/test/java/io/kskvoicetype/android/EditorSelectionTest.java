package io.kskvoicetype.android;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class EditorSelectionTest {
    private static EditorTarget.Selection read(String text, int offset, int start, int end,
            int nodeStart, int nodeEnd) {
        return EditorTarget.Selection.resolve(text, offset, start, end, nodeStart, nodeEnd);
    }

    @Test
    public void knownOffsetComparesAbsolutePositions() {
        var captured = read("привет", 10, 6, 6, -1, -1);
        assertEquals("connection", captured.offsetSource());
        assertTrue(captured.allowsUpdate(16, 16));
        assertFalse(captured.allowsUpdate(15, 15));
    }

    @Test
    public void emptyFieldWithoutOffsetStartsAtZero() {
        var captured = read("", -1, 0, 0, -1, -1);
        assertEquals(0, captured.offset());
        assertEquals("empty", captured.offsetSource());
        assertTrue(captured.allowsUpdate(0, 0));
        assertFalse(captured.allowsUpdate(1, 1));
    }

    @Test
    public void offsetComesFromNodeSelection() {
        var captured = read("привет", -1, 6, 2, 12, 16);
        assertEquals(10, captured.offset());
        assertEquals("node", captured.offsetSource());
        assertTrue(captured.matchesPositions(12, 16));
        assertFalse(captured.allowsUpdate(13, 17));
    }

    @Test
    public void disagreeingNodeSelectionIsRejected() {
        // readSelection() отказывает, когда matchesPositions() узла ложно.
        var otherLength = read("привет", -1, 6, 6, 2, 4);
        assertEquals("unknown", otherLength.offsetSource());
        assertFalse(otherLength.matchesPositions(2, 4));
        var beforeWindow = read("привет", -1, 6, 6, 3, 3);
        assertEquals("unknown", beforeWindow.offsetSource());
        assertFalse(beforeWindow.matchesPositions(3, 3));
    }

    @Test
    public void unknownOffsetComparesTextAroundCursor() {
        var captured = read("привет мир", -1, 6, 6, -1, -1);
        assertEquals(-1, captured.offset());
        assertEquals("unknown", captured.offsetSource());
        assertTrue(captured.allowsUpdate(100, 100));
        assertEquals(captured, read("привет мир", -1, 6, 6, -1, -1));
        assertNotEquals(captured, read("привет всем", -1, 6, 6, -1, -1)); // Текст изменился.
        assertNotEquals(captured, read("привет мир", -1, 3, 3, -1, -1)); // Курсор сдвинулся.
        assertNotEquals(captured, read("привет мир", -1, 0, 6, -1, -1)); // Появилось выделение.
    }
}
