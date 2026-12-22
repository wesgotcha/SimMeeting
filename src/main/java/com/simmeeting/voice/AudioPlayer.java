package com.simmeeting.voice;

import com.simmeeting.exception.VoiceException;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 使用 Java Sound 播放 16-bit 单声道 PCM。打开输出设备失败会同步抛出 VoiceException，
 * 便于调用方立刻退回文字；实际写入与排空在后台线程执行，不阻塞 Swing EDT。
 */
final class AudioPlayer implements AutoCloseable {
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "simmeeting-audio-player");
        t.setDaemon(true);
        return t;
    });
    private volatile SourceDataLine currentLine;

    void playPcm(byte[] pcm, int sampleRate) throws VoiceException {
        if (pcm == null || pcm.length == 0) {
            throw new VoiceException("语音播放失败：合成得到的音频为空。请重试一次；若仍失败，将保留文字回复继续会议。");
        }
        AudioFormat format = new AudioFormat(AudioFormat.Encoding.PCM_SIGNED, sampleRate, 16, 1, 2, sampleRate, false);
        SourceDataLine line;
        try {
            DataLine.Info info = new DataLine.Info(SourceDataLine.class, format);
            if (!AudioSystem.isLineSupported(info)) {
                throw new VoiceException("无法播放语音：当前系统没有可用的音频输出设备。请检查扬声器或耳机是否可用；AI 回复仍会以文字显示，可继续会议。");
            }
            line = (SourceDataLine) AudioSystem.getLine(info);
            line.open(format, Math.max(4096, sampleRate));
            line.start();
        } catch (LineUnavailableException | IllegalArgumentException | SecurityException e) {
            throw new VoiceException("无法播放语音：音频输出设备被占用或不可用（" + e.getClass().getSimpleName()
                    + "）。请检查扬声器/耳机后重试；AI 回复仍会以文字显示，可继续会议。", e);
        }
        stopPlayback();
        currentLine = line;
        executor.submit(() -> {
            try {
                line.write(pcm, 0, pcm.length);
                line.drain();
            } catch (RuntimeException ignored) {
                // 播放中断（用户关闭或停止）时静默结束
            } finally {
                try {
                    line.stop();
                    line.close();
                } catch (RuntimeException ignored) {
                }
                if (currentLine == line) {
                    currentLine = null;
                }
            }
        });
    }

    void stopPlayback() {
        SourceDataLine line = currentLine;
        if (line != null) {
            try {
                line.stop();
                line.flush();
                line.close();
            } catch (RuntimeException ignored) {
            }
            currentLine = null;
        }
    }

    @Override
    public void close() {
        stopPlayback();
        executor.shutdownNow();
    }
}
