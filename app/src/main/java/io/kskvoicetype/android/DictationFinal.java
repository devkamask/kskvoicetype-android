package io.kskvoicetype.android;

import java.util.function.Predicate;

final class DictationFinal {
    enum Result { IGNORED, SAVE_FAILED, HISTORY_ONLY, SENT }

    private boolean released;
    private boolean interrupted;
    private boolean finished;

    void release() {
        released = true;
    }

    void interrupt() {
        interrupted = true;
    }

    Result finish(String text, boolean failed, Predicate<String> save, Predicate<String> insert) {
        if (finished) {
            return Result.IGNORED;
        }
        finished = true;
        if (text.isBlank()) {
            return Result.IGNORED;
        }
        if (!save.test(text)) {
            return Result.SAVE_FAILED;
        }
        return released && !interrupted && !failed && insert.test(text)
                ? Result.SENT : Result.HISTORY_ONLY;
    }
}
