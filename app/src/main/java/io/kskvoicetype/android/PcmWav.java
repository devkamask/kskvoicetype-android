package io.kskvoicetype.android;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

final class PcmWav {
    private static final int RIFF = 0x46464952;
    private static final int WAVE = 0x45564157;
    private static final int FORMAT = 0x20746d66;
    private static final int DATA = 0x61746164;

    private PcmWav() {}

    static float[] decode(byte[] wav) throws IOException {
        ByteBuffer input = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);
        if (input.remaining() < 12 || input.getInt() != RIFF) {
            throw new IOException("Ожидался заголовок RIFF");
        }
        long end = Integer.toUnsignedLong(input.getInt()) + 8;
        if (end < 12 || end > wav.length || input.getInt() != WAVE) {
            throw new IOException("Повреждён заголовок WAV");
        }
        input.limit((int) end);
        boolean validFormat = false;
        int dataOffset = -1;
        int dataSize = 0;
        while (input.remaining() >= 8) {
            int chunk = input.getInt();
            long size = Integer.toUnsignedLong(input.getInt());
            long paddedSize = size + (size & 1);
            if (paddedSize > input.remaining()) {
                throw new IOException("Неполный блок WAV");
            }
            int next = input.position() + (int) paddedSize;
            if (chunk == FORMAT) {
                validFormat = size >= 16 && input.getShort() == 1 && input.getShort() == 1
                        && input.getInt() == 16_000 && input.getInt() == 32_000
                        && input.getShort() == 2 && input.getShort() == 16;
            } else if (chunk == DATA && dataOffset == -1) {
                dataOffset = input.position();
                dataSize = (int) size;
            }
            input.position(next);
        }
        if (!validFormat || dataOffset < 0 || dataSize == 0 || (dataSize & 1) != 0) {
            throw new IOException("Требуется непустой WAV PCM16, моно, 16 кГц");
        }
        input.position(dataOffset);
        float[] samples = new float[dataSize / 2];
        for (int i = 0; i < samples.length; i++) {
            samples[i] = input.getShort() / 32768f;
        }
        return samples;
    }
}
