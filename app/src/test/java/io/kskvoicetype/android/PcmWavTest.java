package io.kskvoicetype.android;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertThrows;

import org.junit.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/** JVM regression test for the audio boundary used by the Android WAV stand. */
public final class PcmWavTest {
    @Test
    public void decodesPcm16AfterPaddedMetadata() throws IOException {
        float[] expected = {-1f, 0f, 32767f / 32768f};
        assertArrayEquals("Expected signed PCM16 samples after padded metadata",
                expected, PcmWav.decode(fixture()), 0f);
    }

    @Test
    public void rejectsTruncatedData() {
        byte[] wav = fixture();
        assertThrows("Accepted truncated data", IOException.class,
                () -> PcmWav.decode(Arrays.copyOf(wav, wav.length - 1)));
    }

    @Test
    public void rejectsUnsupportedChannelCount() {
        byte[] stereo = fixture();
        stereo[22] = 2;
        assertThrows("Accepted unsupported channel count", IOException.class,
                () -> PcmWav.decode(stereo));
    }

    private static byte[] fixture() {
        ByteBuffer wav = ByteBuffer.allocate(60).order(ByteOrder.LITTLE_ENDIAN);
        wav.putInt(0x46464952).putInt(52).putInt(0x45564157); // RIFF, size, WAVE
        wav.putInt(0x20746d66).putInt(16); // fmt
        wav.putShort((short) 1).putShort((short) 1).putInt(16_000).putInt(32_000);
        wav.putShort((short) 2).putShort((short) 16);
        wav.putInt(0x4b4e554a).putInt(1).put((byte) 42).put((byte) 0); // JUNK + padding
        wav.putInt(0x61746164).putInt(6); // data
        wav.putShort(Short.MIN_VALUE).putShort((short) 0).putShort(Short.MAX_VALUE);
        return wav.array();
    }
}
