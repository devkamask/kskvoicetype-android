package io.kskvoicetype.android;

import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import java.io.IOException;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

final class AudioCapture {
    static final String TAG = "KskMicCapture";
    private static final String ASR_TAG = "KskMicAsr";
    private static final int RATE = LocalRecognition.SAMPLE_RATE;
    private static final int BLOCK = LocalRecognition.FRAME_SAMPLES;
    private static final int QUEUED_BLOCKS = 400;
    private static final float[] END = new float[0];
    private static final AtomicLong NEXT_ID = new AtomicLong();

    interface Listener {
        void onLevel(Session session, float rms);
        void onDraft(Session session, String text);
        void onFinished(Session session, String text, boolean failed);
    }

    static final class Session {
        private final AtomicBoolean stopped = new AtomicBoolean();
        private final long id = NEXT_ID.incrementAndGet();
        // The producer reserves one slot for END so releasing AudioRecord never
        // waits for the decoder. Audio accepted before END is always drained.
        private final ArrayBlockingQueue<float[]> audio = new ArrayBlockingQueue<>(QUEUED_BLOCKS + 1);
        private boolean captureFailed;

        void stop() {
            stopped.set(true);
        }
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService captureWorker = Executors.newSingleThreadExecutor();
    private final ExecutorService recognitionWorker = Executors.newSingleThreadExecutor();
    private final Context context;
    private Session current;

    AudioCapture(Context context) {
        this.context = context.getApplicationContext();
    }

    void warmUp() {
        recognitionWorker.execute(() -> {
            try {
                LocalRecognition.prepare(context);
            } catch (IOException | RuntimeException | LinkageError error) {
                Log.w(ASR_TAG, "model preparation failed", error);
            }
        });
    }

    Session start(Listener listener) {
        if (current != null) {
            current.stop();
        }
        Session session = new Session();
        current = session;
        captureWorker.execute(() -> record(session, listener));
        recognitionWorker.execute(() -> recognize(session, listener));
        return session;
    }

    void close() {
        if (current != null) {
            current.stop();
        }
        captureWorker.shutdown();
        recognitionWorker.shutdown();
    }

    private void record(Session session, Listener listener) {
        AudioRecord record = null;
        long startedAt = 0;
        long samples = 0;
        int peak = 0;
        float maxRms = 0;
        boolean failed = false;
        try {
            if (session.stopped.get()) {
                return;
            }
            int minimum = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT);
            if (minimum <= 0) {
                throw new IllegalStateException("Unsupported buffer: " + minimum);
            }
            record = new AudioRecord.Builder()
                    .setAudioSource(MediaRecorder.AudioSource.MIC)
                    .setAudioFormat(new AudioFormat.Builder().setSampleRate(RATE)
                            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                    .setBufferSizeInBytes(Math.max(minimum, 4 * BLOCK * Short.BYTES))
                    .build();
            if (session.stopped.get()) {
                return;
            }
            record.startRecording();
            if (record.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) {
                throw new IllegalStateException("AudioRecord did not start");
            }
            startedAt = SystemClock.elapsedRealtime();
            long nextLevel = startedAt;
            short[] block = new short[BLOCK];
            while (!session.stopped.get()) {
                int count = record.read(block, 0, block.length, AudioRecord.READ_BLOCKING);
                if (count <= 0) {
                    throw new IllegalStateException("AudioRecord.read returned " + count);
                }
                if (samples == 0) {
                    AudioDeviceInfo device = record.getRoutedDevice();
                    Log.i(TAG, "started id=" + session.id + " source=MIC rate=" + record.getSampleRate()
                            + " route_type=" + (device == null ? "unknown" : device.getType()));
                }
                samples += count;
                float[] pcm = new float[count];
                long sumSquares = 0;
                for (int i = 0; i < count; i++) {
                    int value = block[i];
                    peak = Math.max(peak, Math.abs(value));
                    sumSquares += value * value;
                    pcm[i] = value / 32768f;
                }
                if (session.audio.remainingCapacity() <= 1) {
                    throw new IllegalStateException("Recognition queue full");
                }
                session.audio.add(pcm);
                float rms = (float) (Math.sqrt((double) sumSquares / count) / 32768);
                maxRms = Math.max(maxRms, rms);
                long now = SystemClock.elapsedRealtime();
                if (now >= nextLevel) {
                    main.post(() -> {
                        if (!session.stopped.get()) {
                            listener.onLevel(session, rms);
                        }
                    });
                    nextLevel = now + 100;
                }
            }
        } catch (RuntimeException error) {
            failed = !session.stopped.get();
            if (failed) {
                Log.w(TAG, "capture failed", error);
            }
        } finally {
            try {
                if (record != null) {
                    record.release();
                }
            } catch (RuntimeException error) {
                failed = true;
                Log.w(TAG, "release failed", error);
            }
            if (startedAt != 0) {
                Log.i(TAG, "released id=" + session.id + " samples=" + samples + " capture_ms="
                        + (SystemClock.elapsedRealtime() - startedAt)
                        + " peak_pcm16=" + peak + " max_block_rms=" + maxRms);
            }
            session.captureFailed = failed;
            session.audio.add(END);
        }
    }

    private void recognize(Session session, Listener listener) {
        String result = "";
        boolean failed = true;
        try (LocalRecognition recognition = new LocalRecognition(context)) {
            Log.i(ASR_TAG, "start id=" + session.id + " lang=ru");
            int drafts = 0;
            for (float[] pcm = session.audio.take(); pcm != END; pcm = session.audio.take()) {
                String text = recognition.push(pcm, 0, pcm.length);
                if (text != null) {
                    drafts++;
                    if (Log.isLoggable(ASR_TAG, Log.DEBUG)) {
                        Log.d(ASR_TAG, "draft id=" + session.id + " text=" + text);
                    }
                    main.post(() -> listener.onDraft(session, text));
                }
            }
            long finishing = SystemClock.elapsedRealtime();
            result = recognition.finish();
            failed = session.captureFailed;
            Log.i(ASR_TAG, "final id=" + session.id + " empty=" + result.isEmpty()
                    + " drafts=" + drafts + " finish_ms="
                    + (SystemClock.elapsedRealtime() - finishing));
            if (Log.isLoggable(ASR_TAG, Log.DEBUG)) {
                Log.d(ASR_TAG, "result id=" + session.id + " text=" + result);
            }
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException | LinkageError error) {
            Log.w(ASR_TAG, "recognition failed id=" + session.id, error);
        } finally {
            session.stop();
            String text = result;
            boolean reportFailure = failed;
            main.post(() -> {
                if (current == session) {
                    current = null;
                }
                listener.onFinished(session, text, reportFailure);
            });
        }
    }
}
