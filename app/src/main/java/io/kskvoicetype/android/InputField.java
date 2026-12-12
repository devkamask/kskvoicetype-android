package io.kskvoicetype.android;

import android.text.InputType;

final class InputField {
    private InputField() {}

    static boolean isEligible(boolean editable, boolean enabled, boolean visible,
            boolean password, int inputType) {
        if (!editable || !enabled || !visible || password) {
            return false;
        }
        int variation = inputType & InputType.TYPE_MASK_VARIATION;
        return switch (inputType & InputType.TYPE_MASK_CLASS) {
            case InputType.TYPE_CLASS_TEXT -> variation != InputType.TYPE_TEXT_VARIATION_PASSWORD
                    && variation != InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                    && variation != InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD;
            case InputType.TYPE_CLASS_NUMBER -> variation != InputType.TYPE_NUMBER_VARIATION_PASSWORD;
            default -> true;
        };
    }
}
