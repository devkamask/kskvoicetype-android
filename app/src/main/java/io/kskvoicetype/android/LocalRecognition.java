package io.kskvoicetype.android;

import android.content.Context;
import android.content.res.AssetManager;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.zip.GZIPInputStream;

// Each instance belongs to one recognition worker. The model is shared for the process.
final class LocalRecognition implements AutoCloseable {
    static final int SAMPLE_RATE = 16_000;
    static final int FRAME_SAMPLES = SAMPLE_RATE / 50;
    private static boolean prepared;
    private long handle;

    static synchronized void prepare(Context context) throws IOException {
        if (prepared) {
            return;
        }
        System.loadLibrary("wav_stand");
        Path models = context.getFilesDir().toPath().resolve("models-e4faba513");
        Files.createDirectories(models);
        unpack(context.getAssets(), models, "en-ru-uk.tzf");
        unpack(context.getAssets(), models, "silero_vad.onnx");
        String error = nativePrepare(models.toString());
        if (error != null) {
            throw new IOException(error);
        }
        prepared = true;
    }

    LocalRecognition(Context context) throws IOException {
        prepare(context);
        handle = nativeOpen();
        if (handle == 0) {
            throw new IllegalStateException("Recognition model unavailable");
        }
    }

    // Returns null when the visible text has not changed.
    String push(float[] pcm, int offset, int count) {
        if (count < 1 || count > FRAME_SAMPLES) {
            throw new IllegalArgumentException("Invalid frame size: " + count);
        }
        return nativePush(openHandle(), pcm, offset, count);
    }

    String finish() {
        try {
            return nativeFinish(openHandle());
        } finally {
            close();
        }
    }

    private long openHandle() {
        if (handle == 0) {
            throw new IllegalStateException("Recognition already closed");
        }
        return handle;
    }

    @Override
    public void close() {
        if (handle != 0) {
            nativeClose(handle);
            handle = 0;
        }
    }

    private static void unpack(AssetManager assets, Path dir, String name) throws IOException {
        Path file = dir.resolve(name);
        if (Files.isRegularFile(file)) {
            return;
        }
        Path temporary = Files.createTempFile(dir, name, ".tmp");
        try (InputStream data = assets.open(name + ".gzip");
             InputStream gzip = new GZIPInputStream(data)) {
            Files.copy(gzip, temporary, StandardCopyOption.REPLACE_EXISTING);
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static native String nativePrepare(String modelDir);
    private static native long nativeOpen();
    private static native String nativePush(long handle, float[] pcm, int offset, int count);
    private static native String nativeFinish(long handle);
    private static native void nativeClose(long handle);
}
