package io.kskvoicetype.android;

import java.util.ArrayList;
import java.util.List;

public final class DictationFinalTest {
    public static void main(String[] args) {
        var events = new ArrayList<String>();
        var released = new DictationFinal();
        released.release();
        check(run(released, "Проверь pull request.", false, events) == DictationFinal.Result.SENT);
        check(events.equals(List.of("save:Проверь pull request.", "send:Проверь pull request.")));
        events.clear();
        check(run(released, "Повторное завершение", false, events) == DictationFinal.Result.IGNORED);
        check(events.isEmpty());

        var lost = new DictationFinal();
        lost.release();
        lost.interrupt(); // Focus lost while the recognizer was draining.
        check(run(lost, "Цель потеряна", false, events) == DictationFinal.Result.HISTORY_ONLY);
        check(events.equals(List.of("save:Цель потеряна")));
        events.clear();

        var call = new DictationFinal();
        call.interrupt();
        call.release(); // A later release cannot restore permission to insert.
        check(run(call, "Входящий звонок", false, events) == DictationFinal.Result.HISTORY_ONLY);
        check(events.equals(List.of("save:Входящий звонок")));
        events.clear();

        var failed = new DictationFinal();
        failed.release();
        check(run(failed, "Ошибка захвата", true, events) == DictationFinal.Result.HISTORY_ONLY);
        check(events.equals(List.of("save:Ошибка захвата")));
        events.clear();

        check(run(new DictationFinal(), " \n ", false, events) == DictationFinal.Result.IGNORED);
        check(events.isEmpty());

        var storageFailure = new DictationFinal();
        storageFailure.release();
        check(storageFailure.finish("Ошибка диска", false, text -> false, text -> {
            throw new AssertionError("Insertion attempted before the result was saved");
        }) == DictationFinal.Result.SAVE_FAILED);
        System.out.println("DictationFinalTest passed");
    }

    private static DictationFinal.Result run(DictationFinal completion, String text, boolean failed,
            List<String> events) {
        return completion.finish(text, failed, value -> events.add("save:" + value),
                value -> events.add("send:" + value));
    }

    private static void check(boolean condition) {
        if (!condition) {
            throw new AssertionError("Unexpected dictation completion");
        }
    }
}
