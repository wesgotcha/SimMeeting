package com.simmeeting.voice;

import com.simmeeting.exception.VoiceException;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.TargetDataLine;
import java.util.Arrays;
import java.util.function.Consumer;

/**
 * 16kHz / 16-bit / 单声道 PCM 麦克风采集，100ms 一包推给语音识别会话。
 */
final class MicrophoneCapture {
    private static final int CHUNK_BYTES = 3200;

    private final TargetDataLine line;
    private final Thread thread;
    private final Consumer<byte[]> audioConsumer;
    private final Consumer<String> errorConsumer;
    private volatile boolean running;

    MicrophoneCapture(Consumer<byte[]> audioConsumer, Consumer<String> errorConsumer) throws VoiceException {
        this.audioConsumer = audioConsumer;
        this.errorConsumer = errorConsumer == null ? message -> {
        } : errorConsumer;
        AudioFormat format = new AudioFormat(AudioFormat.Encoding.PCM_SIGNED, PcmAudio.SAMPLE_RATE, 16, 1, 2,
                PcmAudio.SAMPLE_RATE, false);
        try {
            DataLine.Info info = new DataLine.Info(TargetDataLine.class, format);
            if (!AudioSystem.isLineSupported(info)) {
                throw new VoiceException("无法访问麦克风：当前系统没有可用的录音输入设备。请连接麦克风并在系统设置中允许应用使用麦克风；也可以直接用文字发言继续会议。");
            }
            this.line = (TargetDataLine) AudioSystem.getLine(info);
            this.line.open(format, CHUNK_BYTES * 4);
        } catch (LineUnavailableException | IllegalArgumentException | SecurityException e) {
            throw new VoiceException("无法访问麦克风：设备被其他程序占用、未授权或不可用（" + e.getClass().getSimpleName()
                    + "）。请关闭占用麦克风的程序、在系统设置中允许麦克风权限后重试；也可以直接用文字发言。", e);
        }
        this.thread = new Thread(this::loop, "simmeeting-mic-capture");
        this.thread.setDaemon(true);
    }

    void start() {
        running = true;
        line.start();
        thread.start();
    }

    private void loop() {
        byte[] buffer = new byte[CHUNK_BYTES];
        try {
            while (running) {
                int read = line.read(buffer, 0, buffer.length);
                if (read > 0 && running) {
                    byte[] chunk = Arrays.copyOf(buffer, read);
                    try {
                        audioConsumer.accept(chunk);
                    } catch (RuntimeException e) {
                        errorConsumer.accept("发送音频数据失败：" + e.getMessage());
                    }
                }
            }
        } catch (RuntimeException e) {
            if (running) {
                errorConsumer.accept("录音读取中断：" + e.getMessage());
            }
        }
    }

    void close() {
        running = false;
        try {
            line.stop();
        } catch (RuntimeException ignored) {
        }
        try {
            line.close();
        } catch (RuntimeException ignored) {
        }
        try {
            thread.join(1500);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
