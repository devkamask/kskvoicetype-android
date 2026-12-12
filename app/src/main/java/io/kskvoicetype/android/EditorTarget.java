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
            Log.i(TAG, "unavailable reason=editor_mismatch editorPackage=" + editor.packageName
                    + " nodePackage=" + node.getPackageName()
                    + " inputType=0x" + Integer.toHexString(editor.inputType));
            return null;
        }
        var connection = input.getCurrentInputConnection();
        Selection selection = readSelection(node, connection);
        return selection == null ? null : new EditorTarget(node, connection, selection);
    }

    boolean stillMatches(AccessibilityNodeInfo focused) {
        boolean sameNode = node.equals(focused);
        Selection current = sameNode ? readSelection(focused, connection) : null;
        Log.i(TAG, "recheck sameNode=" + sameNode + " captured=[" + selection + "] current=[" + current
                + "] sameText=" + (current != null && selection.text().equals(current.text()))
                + (sameNode ? " nodeSelection=" + focused.getTextSelectionStart() + ".."
                        + focused.getTextSelectionEnd() : ""));
        return sameNode && selection.equals(current);
    }

    // Только диагностика: commitText не сообщает, дошёл ли текст.
    void logAfterCommit(String committed) {
        try {
            var after = connection.getSurroundingText(committed.length() + 32, 32, 0);
            if (after == null) {
                Log.i(TAG, "after commit reason=no_surrounding_text");
                return;
            }
            CharSequence text = after.getText();
            int cursor = after.getSelectionStart();
            boolean inserted = cursor >= committed.length() && cursor <= text.length()
                    && committed.contentEquals(text.subSequence(cursor - committed.length(), cursor));
            Log.i(TAG, "after commit inserted=" + inserted + " committedLength=" + committed.length()
                    + " offset=" + after.getOffset() + " sel=" + cursor + ".." + after.getSelectionEnd()
                    + " len=" + text.length() + " offsetSource=" + selection.offsetSource()
                    + " expectedCursor=" + (selection.offset() < 0 ? "unknown"
                            : selection.offset() + Math.min(selection.start(), selection.end())
                                    + committed.length()));
        } catch (RuntimeException error) {
            Log.w(TAG, "after commit check failed", error);
        }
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
        int start = surrounding.getSelectionStart();
        int end = surrounding.getSelectionEnd();
        CharSequence text = surrounding.getText();
        if (start < 0 || end < 0 || start > text.length() || end > text.length()) {
            Log.i(TAG, "unavailable reason=selection_out_of_text sel=" + start + ".." + end
                    + " len=" + text.length());
            return null;
        }
        if (text instanceof Spanned spans) {
            for (Object span : spans.getSpans(0, spans.length(), Object.class)) {
                if ((spans.getSpanFlags(span) & Spanned.SPAN_COMPOSING) != 0) {
                    Log.i(TAG, "unavailable reason=composing_span span=" + spans.getSpanStart(span)
                            + ".." + spans.getSpanEnd(span) + " len=" + text.length());
                    return null;
                }
            }
        }
        int nodeStart = node.getTextSelectionStart();
        int nodeEnd = node.getTextSelectionEnd();
        Selection selection = Selection.resolve(text.toString(), surrounding.getOffset(),
                start, end, nodeStart, nodeEnd);
        if (nodeStart >= 0 && nodeEnd >= 0 && !selection.matchesPositions(nodeStart, nodeEnd)) {
            Log.i(TAG, "unavailable reason=selection_mismatch connection=[" + selection
                    + "] nodeSelection=" + nodeStart + ".." + nodeEnd);
            return null;
        }
        return selection;
    }

    // offset == -1 — поле не сообщило, где в нём лежит прочитанный кусок (например, Compose).
    record Selection(String text, int offset, int start, int end, String offsetSource) {
        static Selection resolve(String text, int connectionOffset, int start, int end,
                int nodeStart, int nodeEnd) {
            if (connectionOffset >= 0) {
                return new Selection(text, connectionOffset, start, end, "connection");
            }
            if (nodeStart >= 0 && nodeEnd >= 0
                    && Math.abs(nodeEnd - nodeStart) == Math.abs(end - start)
                    && Math.min(nodeStart, nodeEnd) >= Math.min(start, end)) {
                return new Selection(text, Math.min(nodeStart, nodeEnd) - Math.min(start, end),
                        start, end, "node");
            }
            if (text.isEmpty()) {
                return new Selection(text, 0, start, end, "empty");
            }
            return new Selection(text, -1, start, end, "unknown");
        }

        // Текст поля в лог не пишем, только длину и позиции.
        @Override
        public String toString() {
            return "offset=" + offset + " offsetSource=" + offsetSource
                    + " sel=" + start + ".." + end + " len=" + text.length();
        }

        boolean matchesNodeSelection(AccessibilityNodeInfo node) {
            int nodeStart = node.getTextSelectionStart();
            int nodeEnd = node.getTextSelectionEnd();
            return nodeStart < 0 || nodeEnd < 0 || matchesPositions(nodeStart, nodeEnd);
        }

        // Без offset позиции из onUpdateSelection сравнить не с чем: решает stillMatches().
        boolean allowsUpdate(int selectionStart, int selectionEnd) {
            return offset < 0 || matchesPositions(selectionStart, selectionEnd);
        }

        boolean matchesPositions(int selectionStart, int selectionEnd) {
            if (offset < 0) {
                // Только то, что проверяемо: длина выделения и что позиция не меньше, чем в куске.
                return Math.abs(selectionEnd - selectionStart) == Math.abs(end - start)
                        && Math.min(selectionStart, selectionEnd) >= Math.min(start, end);
            }
            return offset + Math.min(start, end) == Math.min(selectionStart, selectionEnd)
                    && offset + Math.max(start, end) == Math.max(selectionStart, selectionEnd);
        }
    }
}
