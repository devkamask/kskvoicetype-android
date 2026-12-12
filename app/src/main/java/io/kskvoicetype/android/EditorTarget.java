package io.kskvoicetype.android;

import android.accessibilityservice.InputMethod;
import android.text.Spanned;
import android.text.TextUtils;
import android.util.Log;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.InputConnection;

record EditorTarget(AccessibilityNodeInfo node, InputMethod.AccessibilityInputConnection connection,
        Selection selection) {
    private static final String TAG = "KskEditorTarget";

    static EditorTarget capture(AccessibilityNodeInfo node, InputMethod input) {
        var editor = input == null ? null : input.getCurrentInputEditorInfo();
        if (editor == null) {
            Log.i(TAG, "unavailable reason=no_editor");
            return null;
        }
        if (!TextUtils.equals(editor.packageName, node.getPackageName())
                || !InputField.isEligible(true, true, true, false, editor.inputType)) {
            Log.i(TAG, "unavailable reason=editor_mismatch");
            return null;
        }
        var connection = input.getCurrentInputConnection();
        Selection selection = readSelection(node, connection);
        return selection == null ? null : new EditorTarget(node, connection, selection);
    }

    boolean stillMatches(AccessibilityNodeInfo focused) {
        return node.equals(focused) && selection.equals(readSelection(focused, connection));
    }

    private static Selection readSelection(AccessibilityNodeInfo node,
            InputMethod.AccessibilityInputConnection connection) {
        if (connection == null) {
            Log.i(TAG, "unavailable reason=no_connection");
            return null;
        }
        var surrounding = connection.getSurroundingText(32, 32, InputConnection.GET_TEXT_WITH_STYLES);
        if (surrounding == null) {
            Log.i(TAG, "unavailable reason=no_surrounding_text");
            return null;
        }
        if (surrounding.getOffset() < 0) {
            Log.i(TAG, "unavailable reason=no_selection_offset");
            return null;
        }
        int start = surrounding.getSelectionStart();
        int end = surrounding.getSelectionEnd();
        CharSequence text = surrounding.getText();
        if (start < 0 || end < 0 || start > text.length() || end > text.length()) {
            return null;
        }
        if (text instanceof Spanned spans) {
            for (Object span : spans.getSpans(0, spans.length(), Object.class)) {
                if ((spans.getSpanFlags(span) & Spanned.SPAN_COMPOSING) != 0) {
                    return null;
                }
            }
        }
        Selection selection = new Selection(text.toString(), surrounding.getOffset(), start, end);
        int nodeStart = node.getTextSelectionStart();
        int nodeEnd = node.getTextSelectionEnd();
        if (nodeStart >= 0 && nodeEnd >= 0 && !selection.matchesPositions(nodeStart, nodeEnd)) {
            Log.i(TAG, "unavailable reason=selection_mismatch");
            return null;
        }
        return selection;
    }

    record Selection(String text, int offset, int start, int end) {
        boolean matchesNodeSelection(AccessibilityNodeInfo node) {
            int nodeStart = node.getTextSelectionStart();
            int nodeEnd = node.getTextSelectionEnd();
            return nodeStart < 0 || nodeEnd < 0 || matchesPositions(nodeStart, nodeEnd);
        }

        boolean matchesPositions(int selectionStart, int selectionEnd) {
            return offset + Math.min(start, end) == Math.min(selectionStart, selectionEnd)
                    && offset + Math.max(start, end) == Math.max(selectionStart, selectionEnd);
        }
    }
}
