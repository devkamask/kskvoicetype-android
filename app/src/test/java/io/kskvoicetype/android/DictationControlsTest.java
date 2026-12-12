package io.kskvoicetype.android;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.text.InputType;

import org.junit.Test;

public final class DictationControlsTest {
    @Test
    public void gesture() {
        PressGesture gesture = new PressGesture(10);
        gesture.down();
        assertFalse("movement at touch slop", gesture.move(6, 8));
        assertEquals("short tap", PressGesture.State.PENDING, gesture.end());
        assertFalse("timer after release", gesture.hold());

        gesture.down();
        assertTrue("diagonal drag", gesture.move(8, 8));
        assertFalse("drag blocks recording", gesture.hold());
        assertTrue("drag stays active after returning", gesture.move(0, 0));
        assertEquals("drag release", PressGesture.State.DRAGGING, gesture.end());

        gesture.down();
        assertTrue("first capture", gesture.hold());
        assertFalse("duplicate timer", gesture.hold());
        assertFalse("movement during capture", gesture.move(40, 0));
        assertEquals("stop first capture", PressGesture.State.HELD, gesture.end());
        gesture.down();
        assertTrue("second capture", gesture.hold());
        assertEquals("cancel second capture", PressGesture.State.HELD, gesture.end());
        assertEquals("duplicate cancel", PressGesture.State.IDLE, gesture.end());
    }

    @Test
    public void eligibleFields() {
        int text = InputType.TYPE_CLASS_TEXT;
        assertTrue("plain text", InputField.isEligible(true, true, true, false, text));
        assertTrue("unspecified input type", InputField.isEligible(true, true, true, false, 0));
        assertFalse("read-only", InputField.isEligible(false, true, true, false, text));
        assertFalse("disabled", InputField.isEligible(true, false, true, false, text));
        assertFalse("hidden", InputField.isEligible(true, true, false, false, text));
        assertFalse("password marker", InputField.isEligible(true, true, true, true, text));
        for (int password : new int[]{InputType.TYPE_TEXT_VARIATION_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD}) {
            assertFalse("text password", InputField.isEligible(true, true, true, false,
                    text | password | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS));
        }
        assertFalse("numeric password", InputField.isEligible(true, true, true, false,
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD));
    }
}
