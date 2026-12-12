package io.kskvoicetype.android;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;
import java.util.stream.Collectors;

@RunWith(AndroidJUnit4.class)
public final class HistoryChecks {
    private static final String TEST_DATABASE = "dictation-history-test.db";

    @Test
    public void keepsLatestEntriesAndLimit() {
        var context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        context.deleteDatabase(TEST_DATABASE);
        var history = new DictationHistory(context, TEST_DATABASE);
        try {
            assertEquals("default limit", 5, history.read().limit());
            for (int id = 1; id <= 6; id++) {
                assertTrue("save " + id, history.save("id-" + id, "заказ " + id + " pull request"));
            }
            assertFalse("duplicate session", history.save("id-6", "duplicate"));
            assertEquals("trim and sort",
                    List.of("заказ 6 pull request", "заказ 5 pull request", "заказ 4 pull request",
                            "заказ 3 pull request", "заказ 2 pull request"),
                    texts(history));
            history.setLimit(2);
            history.close();
            assertEquals("limit after reopening database", 2, history.read().limit());
            assertEquals("rows after reopening database",
                    List.of("заказ 6 pull request", "заказ 5 pull request"), texts(history));
        } finally {
            history.close();
            context.deleteDatabase(TEST_DATABASE);
        }
    }

    private static List<String> texts(DictationHistory history) {
        return history.read().entries().stream().map(DictationHistory.Entry::text)
                .collect(Collectors.toList());
    }
}
