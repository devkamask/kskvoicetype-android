package io.kskvoicetype.android;

import android.app.Instrumentation;
import android.os.Build;
import android.os.SystemClock;
import android.util.Log;

import java.io.IOException;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.atomic.AtomicReference;

// Feed the real decoder queue on a muted emulator. Reflection is confined to the test APK.
final class FixtureAudio {
    private final Instrumentation instrumentation;
    private final Field capture = field(MicrophoneService.class, "audio");
    private final Field current = field(AudioCapture.class, "current");
    private final Field queue = field(AudioCapture.Session.class, "audio");

    FixtureAudio(Instrumentation instrumentation) throws ReflectiveOperationException {
        this.instrumentation = instrumentation;
    }

    void feed(int count) throws IOException, ReflectiveOperationException {
        if (!Build.PRODUCT.startsWith("sdk_gphone")) {
            throw new IllegalStateException("Use this fixture on the emulator");
        }
        List<float[]> frames = frames();
        long deadline = SystemClock.elapsedRealtime() + 180_000;
        AudioCapture.Session previous = null;
        int fed = 0;
        Log.i("KskFixtureAudio", "ready");
        while (fed < count && SystemClock.elapsedRealtime() < deadline) {
            var session = currentSession();
            if (session != null && session != previous) {
                audioFrames(session).addAll(frames);
                previous = session;
                Log.i("KskFixtureAudio", "fed session " + ++fed);
            }
            SystemClock.sleep(50);
        }
        while (previous != null && currentSession() == previous
                && SystemClock.elapsedRealtime() < deadline) {
            SystemClock.sleep(50);
        }
        if (fed != count || SystemClock.elapsedRealtime() >= deadline) {
            throw new IllegalStateException("Timed out after feeding " + fed + " sessions");
        }
    }

    private List<float[]> frames() throws IOException {
        try (var wav = instrumentation.getTargetContext().getAssets().open("ru.wav")) {
            float[] pcm = PcmWav.decode(wav.readAllBytes());
            var frames = new ArrayList<float[]>();
            for (int offset = 0; offset < pcm.length; offset += LocalRecognition.FRAME_SAMPLES) {
                frames.add(Arrays.copyOfRange(pcm, offset,
                        Math.min(offset + LocalRecognition.FRAME_SAMPLES, pcm.length)));
            }
            return frames;
        }
    }

    private AudioCapture.Session currentSession() {
        var session = new AtomicReference<AudioCapture.Session>();
        instrumentation.runOnMainSync(() -> {
            try {
                var service = MicrophoneService.active();
                if (service != null) {
                    session.set((AudioCapture.Session) current.get(capture.get(service)));
                }
            } catch (IllegalAccessException error) {
                throw new AssertionError(error);
            }
        });
        return session.get();
    }

    @SuppressWarnings("unchecked")
    private ArrayBlockingQueue<float[]> audioFrames(AudioCapture.Session session)
            throws IllegalAccessException {
        return (ArrayBlockingQueue<float[]>) queue.get(session);
    }

    private static Field field(Class<?> type, String name) throws NoSuchFieldException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }
}
