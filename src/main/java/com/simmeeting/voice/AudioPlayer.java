package com.simmeeting.voice;

import com.simmeeting.exception.VoiceException;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 使用 Java Sound 播放 16-bit 单声道 PCM。所有语音按调用顺序在单线程中排队播放：
 * 不打断正在播放的上一条；每条开头先写入一段保护静音再启动设备（避免吞首字），
 * 结尾留出自然停顿。打开输出设备失败会同步抛出 VoiceException，便于调用方立刻退回文字。
 */
final class AudioPlayer implements AutoCloseable {
    static final int START_SILENCE_MS = 120;
    static final int GAP_SILENCE_MS = 240;

    interface OutputLines {
        boolean isSupported(AudioFormat format);

        SourceDataLine open(AudioFormat format, int bufferBytes)
                throws LineUnavailableException, IllegalArgumentException, SecurityException;
    }

    private static final OutputLines SYSTEM_LINES = new OutputLines() {
        @Override
        public boolean isSupported(AudioFormat format) {
            return AudioSystem.isLineSupported(new DataLine.Info(SourceDataLine.class, format));
        }

        @Override
        public SourceDataLine open(AudioFormat format, int bufferBytes) throws LineUnavailableException {
            SourceDataLine line = (SourceDataLine) AudioSystem.getLine(new DataLine.Info(SourceDataLine.class, format));
            line.open(format, bufferBytes);
            return line;
        }
    };

    private final OutputLines outputLines;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "simmeeting-audio-player");
        t.setDaemon(true);
        return t;
    });
    private final AtomicLong generation = new AtomicLong();
    private final AtomicInteger pending = new AtomicInteger();
    private final Object lineLock = new Object();
    private volatile SourceDataLine currentLine;
    private volatile boolean closed;

    AudioPlayer() {
        this(SYSTEM_LINES);
    }

    AudioPlayer(OutputLines outputLines) {
        this.outputLines = outputLines == null ? SYSTEM_LINES : outputLines;
    }

    void playPcm(byte[] pcm, int sampleRate) throws VoiceException {
        playPcm(pcm, sampleRate, null);
    }

    /**
     * @param onPlaybackStart 音频真正开始播放（输出线已启动）时在音频线程回调一次；
     *                        音频排队前被取消时不回调，打开输出线失败但条目仍有效时也会回调以显示文字。
     */
    void playPcm(byte[] pcm, int sampleRate, Runnable onPlaybackStart) throws VoiceException {
        if (pcm == null || pcm.length == 0) {
            throw new VoiceException("语音播放失败：合成得到的音频为空。请重试一次；若仍失败，将保留文字回复继续会议。");
        }
        if (closed) {
            throw new VoiceException("无法播放语音：语音服务已关闭。请重新进入会议或重启程序；AI 回复仍会以文字显示。");
        }
        AudioFormat format = formatOf(sampleRate);
        boolean supported;
        try {
            supported = outputLines.isSupported(format);
        } catch (RuntimeException e) {
            supported = false;
        }
        if (!supported) {
            throw noDeviceException(null);
        }

        SourceDataLine preopened = null;
        long token;
        synchronized (lineLock) {
            token = generation.get();
            if (pending.get() == 0) {
                preopened = openLine(format, sampleRate);
            }
            pending.incrementAndGet();
        }
        final SourceDataLine lineForClip = preopened;
        final Runnable startCallback = onPlaybackStart;
        try {
            executor.submit(() -> playClip(pcm, sampleRate, token, lineForClip, startCallback));
        } catch (RuntimeException e) {
            pending.decrementAndGet();
            closeQuietly(lineForClip);
            throw new VoiceException("无法调度语音播放（" + e.getClass().getSimpleName()
                    + "）。请重试；若仍失败，将保留文字回复继续会议。", e);
        }
    }

    boolean isSpeaking() {
        return pending.get() > 0;
    }

    /**
     * 只用于离开会议/关闭服务：停止当前音频，并让尚未开始播放的排队条目快速跳过。
     * 连续调用 speak() 不会触发本方法。
     */
    void stopPlayback() {
        generation.incrementAndGet();
        SourceDataLine line;
        synchronized (lineLock) {
            line = currentLine;
            currentLine = null;
        }
        if (line != null) {
            stopAndClose(line);
        }
    }

    @Override
    public void close() {
        closed = true;
        stopPlayback();
        executor.shutdownNow();
    }

    private void playClip(byte[] pcm, int sampleRate, long token, SourceDataLine preopened,
                          Runnable onPlaybackStart) {
        SourceDataLine line = preopened;
        boolean startNotified = false;
        try {
            if (closed || token != generation.get()) {
                return;
            }
            AudioFormat format = formatOf(sampleRate);
            if (line == null) {
                line = openLine(format, sampleRate);
            }
            synchronized (lineLock) {
                if (closed || token != generation.get()) {
                    return;
                }
                currentLine = line;
            }
            // 在 start 前把保护静音写入缓冲区，避免设备启动空窗吞掉正文首字。
            writeFully(line, silence(sampleRate, START_SILENCE_MS), token);
            if (closed || token != generation.get()) {
                return;
            }
            line.start();
            startNotified = true;
            fireStart(onPlaybackStart);
            writeFully(line, pcm, token);
            if (token != generation.get() || closed) {
                return;
            }
            writeFully(line, silence(sampleRate, GAP_SILENCE_MS), token);
            if (token != generation.get() || closed) {
                return;
            }
            line.drain();
        } catch (VoiceException | RuntimeException ignored) {
            // 单条播放失败或播放中被 stopPlayback 关闭时静默结束，不打断后续条目
        } finally {
            if (!startNotified && onPlaybackStart != null && !closed && token == generation.get()) {
                fireStart(onPlaybackStart);
            }
            closeQuietly(line);
            synchronized (lineLock) {
                if (currentLine == line) {
                    currentLine = null;
                }
            }
            pending.decrementAndGet();
        }
    }

    private static void fireStart(Runnable callback) {
        if (callback == null) {
            return;
        }
        try {
            callback.run();
        } catch (RuntimeException ignored) {
            // 回调用于界面显示，异常不影响音频播放
        }
    }

    private SourceDataLine openLine(AudioFormat format, int sampleRate) throws VoiceException {
        int bufferBytes = Math.max(8192, sampleRate * 2);
        try {
            return outputLines.open(format, bufferBytes);
        } catch (LineUnavailableException | IllegalArgumentException | SecurityException e) {
            throw noDeviceException(e);
        }
    }

    private static VoiceException noDeviceException(Throwable cause) {
        String detail = cause == null ? "" : "（" + cause.getClass().getSimpleName() + "）";
        return cause == null
                ? new VoiceException("无法播放语音：当前系统没有可用的音频输出设备。请检查扬声器或耳机是否可用；AI 回复仍会以文字显示，可继续会议。")
                : new VoiceException("无法播放语音：音频输出设备被占用或不可用" + detail
                        + "。请检查扬声器/耳机后重试；AI 回复仍会以文字显示，可继续会议。", cause);
    }

    private static AudioFormat formatOf(int sampleRate) {
        return new AudioFormat(AudioFormat.Encoding.PCM_SIGNED, sampleRate, 16, 1, 2, sampleRate, false);
    }

    private static byte[] silence(int sampleRate, int milliseconds) {
        int bytes = Math.max(0, milliseconds) * sampleRate * 2 / 1000;
        return new byte[bytes];
    }

    private void writeFully(SourceDataLine line, byte[] data, long token) {
        int offset = 0;
        while (offset < data.length) {
            if (closed || token != generation.get()) {
                return;
            }
            int written;
            try {
                written = line.write(data, offset, data.length - offset);
            } catch (RuntimeException e) {
                return;
            }
            if (written <= 0) {
                return;
            }
            offset += written;
        }
    }

    private static void closeQuietly(SourceDataLine line) {
        if (line == null) {
            return;
        }
        try {
            line.stop();
        } catch (RuntimeException ignored) {
        }
        try {
            line.close();
        } catch (RuntimeException ignored) {
        }
    }

    private static void stopAndClose(SourceDataLine line) {
        try {
            line.stop();
            line.flush();
            line.close();
        } catch (RuntimeException ignored) {
        }
    }
}
