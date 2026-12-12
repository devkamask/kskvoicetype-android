package io.kskvoicetype.android;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public final class DictationFinalTest {
    private final List<String> events = new ArrayList<>();

    @Test
    public void savesBeforeSendingOnce() {
        var released = new DictationFinal();
        released.release();
        assertEquals(DictationFinal.Result.SENT, run(released, "Проверь pull request.", false));
        assertEquals(List.of("save:Проверь pull request.", "send:Проверь pull request."), events);
        events.clear();
        assertEquals(DictationFinal.Result.IGNORED, run(released, "Повторное завершение", false));
        assertTrue(events.isEmpty());
    }

    @Test
    public void lostFocusKeepsHistoryOnly() {
        var lost = new DictationFinal();
        lost.release();
        lost.interrupt(); // Focus lost while the recognizer was draining.
        assertEquals(DictationFinal.Result.HISTORY_ONLY, run(lost, "Цель потеряна", false));
        assertEquals(List.of("save:Цель потеряна"), events);
    }

    @Test
    public void callKeepsHistoryOnly() {
        var call = new DictationFinal();
        call.interrupt();
        call.release(); // A later release cannot restore permission to insert.
        assertEquals(DictationFinal.Result.HISTORY_ONLY, run(call, "Входящий звонок", false));
        assertEquals(List.of("save:Входящий звонок"), events);
    }

    @Test
    public void captureFailureKeepsHistoryOnly() {
        var failed = new DictationFinal();
        failed.release();
        assertEquals(DictationFinal.Result.HISTORY_ONLY, run(failed, "Ошибка захвата", true));
        assertEquals(List.of("save:Ошибка захвата"), events);
    }

    @Test
    public void silenceIsIgnored() {
        assertEquals(DictationFinal.Result.IGNORED, run(new DictationFinal(), " \n ", false));
        assertTrue(events.isEmpty());
    }

    @Test
    public void saveFailureDoesNotInsert() {
        var storageFailure = new DictationFinal();
        storageFailure.release();
        assertEquals(DictationFinal.Result.SAVE_FAILED,
                storageFailure.finish("Ошибка диска", false, text -> false, text -> {
                    throw new AssertionError("Insertion attempted before the result was saved");
                }));
    }

    private DictationFinal.Result run(DictationFinal completion, String text, boolean failed) {
        return completion.finish(text, failed, value -> events.add("save:" + value),
                value -> events.add("send:" + value));
    }
}
