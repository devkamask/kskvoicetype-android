package io.kskvoicetype.android;

import static org.junit.Assume.assumeTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.IOException;

// Not a check: a manual WAV feed for the emulator, skipped unless fixture_sessions is passed.
@RunWith(AndroidJUnit4.class)
public final class FixtureAudioRun {
    @Test
    public void feedWavSessions() throws IOException, ReflectiveOperationException {
        int sessions = Integer.parseInt(
                InstrumentationRegistry.getArguments().getString("fixture_sessions", "0"));
        assumeTrue(sessions > 0);
        new FixtureAudio(InstrumentationRegistry.getInstrumentation()).feed(sessions);
    }
}
