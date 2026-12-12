package io.kskvoicetype.android;

import android.text.InputType;

public final class DictationControlsTest {
    public static void main(String[] args) {
        PressGesture gesture = new PressGesture(10);
        gesture.down();
        check(!gesture.move(6, 8), "movement at touch slop");
        check(gesture.end() == PressGesture.State.PENDING, "short tap");
        check(!gesture.hold(), "timer after release");

        gesture.down();
        check(gesture.move(8, 8), "diagonal drag");
        check(!gesture.hold(), "drag blocks recording");
        check(gesture.move(0, 0), "drag stays active after returning");
        check(gesture.end() == PressGesture.State.DRAGGING, "drag release");

        gesture.down();
        check(gesture.hold(), "first capture");
        check(!gesture.hold(), "duplicate timer");
        check(!gesture.move(40, 0), "movement during capture");
        check(gesture.end() == PressGesture.State.HELD, "stop first capture");
        gesture.down();
        check(gesture.hold(), "second capture");
        check(gesture.end() == PressGesture.State.HELD, "cancel second capture");
        check(gesture.end() == PressGesture.State.IDLE, "duplicate cancel");

        int text = InputType.TYPE_CLASS_TEXT;
        check(InputField.isEligible(true, true, true, false, text), "plain text");
        check(InputField.isEligible(true, true, true, false, 0), "unspecified input type");
        check(!InputField.isEligible(false, true, true, false, text), "read-only");
        check(!InputField.isEligible(true, false, true, false, text), "disabled");
        check(!InputField.isEligible(true, true, false, false, text), "hidden");
        check(!InputField.isEligible(true, true, true, true, text), "password marker");
        for (int password : new int[]{InputType.TYPE_TEXT_VARIATION_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD}) {
            check(!InputField.isEligible(true, true, true, false,
                    text | password | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS), "text password");
        }
        check(!InputField.isEligible(true, true, true, false,
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD),
                "numeric password");
        System.out.println("Dictation gesture and field checks passed");
    }

    private static void check(boolean condition, String label) {
        if (!condition) {
            throw new AssertionError(label);
        }
    }
}
