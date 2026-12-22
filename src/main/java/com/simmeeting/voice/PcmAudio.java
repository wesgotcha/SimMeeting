package com.simmeeting.voice;

import java.io.ByteArrayOutputStream;

/**
 * PCM 16-bit 单声道小端音频工具。
 */
public final class PcmAudio {
    public static final int SAMPLE_RATE = 16000;
    public static final int BYTES_PER_MS = SAMPLE_RATE * 2 / 1000;

    private PcmAudio() {
    }

    public static byte[] silence(int milliseconds) {
        return new byte[Math.max(0, milliseconds) * BYTES_PER_MS];
    }

    /**
     * 给原始 PCM 加上标准 44 字节 WAV 头，用于文件语音实现和调试留档。
     */
    public static byte[] wrapWav(byte[] pcm, int sampleRate) {
        byte[] header = new byte[44];
        int dataLen = pcm.length;
        int byteRate = sampleRate * 2;
        writeAscii(header, 0, "RIFF");
        writeIntLE(header, 4, 36 + dataLen);
        writeAscii(header, 8, "WAVE");
        writeAscii(header, 12, "fmt ");
        writeIntLE(header, 16, 16);
        writeShortLE(header, 20, (short) 1);
        writeShortLE(header, 22, (short) 1);
        writeIntLE(header, 24, sampleRate);
        writeIntLE(header, 28, byteRate);
        writeShortLE(header, 32, (short) 2);
        writeShortLE(header, 34, (short) 16);
        writeAscii(header, 36, "data");
        writeIntLE(header, 40, dataLen);
        ByteArrayOutputStream out = new ByteArrayOutputStream(44 + dataLen);
        out.write(header, 0, 44);
        out.write(pcm, 0, dataLen);
        return out.toByteArray();
    }

    /**
     * 生成一段柔和的提示音 PCM，供离线文件语音演示使用。
     */
    public static byte[] tonePcm(int[] frequencies, int millisPerTone, double amplitude) {
        int totalSamples = SAMPLE_RATE * millisPerTone * frequencies.length / 1000;
        byte[] pcm = new byte[totalSamples * 2];
        int samplesPerTone = SAMPLE_RATE * millisPerTone / 1000;
        for (int i = 0; i < totalSamples; i++) {
            int toneIndex = Math.min(frequencies.length - 1, i / samplesPerTone);
            int local = i % samplesPerTone;
            double fade = Math.min(1.0, Math.min(local, samplesPerTone - local) / (SAMPLE_RATE * 0.02));
            double sample = Math.sin(2 * Math.PI * frequencies[toneIndex] * i / SAMPLE_RATE) * amplitude * fade;
            short value = (short) (sample * Short.MAX_VALUE);
            pcm[i * 2] = (byte) (value & 0xFF);
            pcm[i * 2 + 1] = (byte) ((value >> 8) & 0xFF);
        }
        return pcm;
    }

    private static void writeAscii(byte[] buffer, int offset, String text) {
        for (int i = 0; i < text.length(); i++) {
            buffer[offset + i] = (byte) text.charAt(i);
        }
    }

    private static void writeIntLE(byte[] buffer, int offset, int value) {
        buffer[offset] = (byte) (value & 0xFF);
        buffer[offset + 1] = (byte) ((value >> 8) & 0xFF);
        buffer[offset + 2] = (byte) ((value >> 16) & 0xFF);
        buffer[offset + 3] = (byte) ((value >> 24) & 0xFF);
    }

    private static void writeShortLE(byte[] buffer, int offset, short value) {
        buffer[offset] = (byte) (value & 0xFF);
        buffer[offset + 1] = (byte) ((value >> 8) & 0xFF);
    }
}
