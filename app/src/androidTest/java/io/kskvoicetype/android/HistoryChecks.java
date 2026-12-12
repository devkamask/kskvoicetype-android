package io.kskvoicetype.android;

import android.app.Activity;
import android.app.Instrumentation;
import android.os.Bundle;

import java.util.List;
import java.io.IOException;
import java.util.stream.Collectors;

public final class HistoryChecks extends Instrumentation {
    private static final String TEST_DATABASE = "dictation-history-test.db";
    private int fixtureSessions;

    @Override
    public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        fixtureSessions = Integer.parseInt(arguments.getString("fixture_sessions", "0"));
        start();
    }

    @Override
    public void onStart() {
        if (fixtureSessions > 0) {
            runAudioFixture();
            return;
        }
        var context = getTargetContext();
        var result = new Bundle();
        int code = Activity.RESULT_CANCELED;
        context.deleteDatabase(TEST_DATABASE);
        var history = new DictationHistory(context, TEST_DATABASE);
        try {
            require(history.read().limit() == 5, "default limit");
            for (int id = 1; id <= 6; id++) {
                require(history.save("id-" + id, "заказ " + id + " pull request"), "save " + id);
            }
            require(!history.save("id-6", "duplicate"), "duplicate session");
            require(texts(history).equals(List.of("заказ 6 pull request", "заказ 5 pull request",
                    "заказ 4 pull request", "заказ 3 pull request", "заказ 2 pull request")),
                    "trim and sort");
            history.setLimit(2);
            history.close();
            require(history.read().limit() == 2, "limit after reopening database");
            require(texts(history).equals(List.of("заказ 6 pull request", "заказ 5 pull request")),
                    "rows after reopening database");
            code = Activity.RESULT_OK;
            result.putString("stream", "\nHistoryChecks passed\n");
        } catch (AssertionError | RuntimeException error) {
            result.putString("stream", "\nHistoryChecks failed: " + error + "\n");
        } finally {
            history.close();
            context.deleteDatabase(TEST_DATABASE);
            finish(code, result);
        }
    }

    private void runAudioFixture() {
        var result = new Bundle();
        int code = Activity.RESULT_CANCELED;
        try {
            new FixtureAudio(this).feed(fixtureSessions);
            code = Activity.RESULT_OK;
            result.putString("stream", "\nWAV fixture fed " + fixtureSessions + " sessions\n");
        } catch (IOException | ReflectiveOperationException | RuntimeException error) {
            result.putString("stream", "\nWAV fixture failed: " + error + "\n");
        } finally {
            finish(code, result);
        }
    }

    private static List<String> texts(DictationHistory history) {
        return history.read().entries().stream().map(DictationHistory.Entry::text)
                .collect(Collectors.toList());
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
