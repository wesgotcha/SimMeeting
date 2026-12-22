package com.simmeeting.voice;

import com.simmeeting.exception.VoiceException;
import com.simmeeting.model.Role;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * 离线“文件语音”实现：识别时读取 data/voice/mock_transcript.txt 作为语音内容，
 * 合成时把提示音 WAV 写入 data/voice/out/ 并（可选）播放。用于无麦克风/无云凭据时的稳定演示与测试。
 */
public class FileVoiceService implements VoiceService {
    public static final String DEFAULT_TRANSCRIPT = "我建议先明确本轮的验收标准，再讨论排期和风险，核心流程必须能现场演示。";
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss_SSS");

    private final Path voiceDir;
    private final Path transcriptFile;
    private final Path outputDir;
    private final boolean enablePlayback;
    private final AudioPlayer player = new AudioPlayer();
    private final AtomicInteger counter = new AtomicInteger();

    public FileVoiceService(Path voiceDir, boolean enablePlayback) {
        this.voiceDir = voiceDir;
        this.transcriptFile = voiceDir.resolve("mock_transcript.txt");
        this.outputDir = voiceDir.resolve("out");
        this.enablePlayback = enablePlayback;
        ensureDefaultTranscript();
    }

    private void ensureDefaultTranscript() {
        try {
            Files.createDirectories(voiceDir);
            if (!Files.exists(transcriptFile)) {
                Files.writeString(transcriptFile,
                        "# 离线语音演示：点击“语音发言”并结束后，程序会读取本文件（忽略以 # 开头的行）作为识别文本。\n"
                                + DEFAULT_TRANSCRIPT + "\n", StandardCharsets.UTF_8);
            }
        } catch (IOException ignored) {
            // 目录不可写时在真正使用语音/保存时再给出明确错误
        }
    }

    @Override
    public String providerName() {
        return "文件语音（离线演示）";
    }

    @Override
    public boolean isCloud() {
        return false;
    }

    @Override
    public VoiceInputSession startInput(Consumer<String> partialListener) {
        return new VoiceInputSession() {
            private boolean cancelled;

            @Override
            public String finish() throws VoiceException {
                if (cancelled) {
                    throw new VoiceException("离线语音输入已取消。如需重新录音，请再次点击“语音发言”；也可以直接用文字输入。");
                }
                try {
                    if (!Files.exists(transcriptFile)) {
                        ensureDefaultTranscript();
                    }
                    String raw = Files.readString(transcriptFile, StandardCharsets.UTF_8);
                    String text = raw.lines().map(String::trim)
                            .filter(line -> !line.isEmpty() && !line.startsWith("#"))
                            .reduce("", (a, b) -> a + b);
                    if (text.isBlank()) {
                        throw new VoiceException("离线语音识别结果为空：" + transcriptFile
                                + " 中没有有效文本。请写入一行模拟发言后重试，或直接用文字输入。");
                    }
                    if (partialListener != null) {
                        partialListener.accept(text);
                    }
                    return text;
                } catch (IOException e) {
                    throw new VoiceException("离线语音读取失败：" + transcriptFile
                            + "。请检查文件读取权限；也可以直接用文字输入继续会议。", e);
                }
            }

            @Override
            public void cancel() {
                cancelled = true;
            }
        };
    }

    @Override
    public void speak(String text, Role role, Runnable onPlaybackStart) throws VoiceException {
        String roleId = role == null ? "R00" : role.getId();
        byte[] pcm = PcmAudio.tonePcm(new int[]{523, 659, 784}, 180, 0.18);
        byte[] wav = PcmAudio.wrapWav(pcm, PcmAudio.SAMPLE_RATE);
        try {
            Files.createDirectories(outputDir);
            String name = "offline_tts_" + roleId + "_" + LocalDateTime.now().format(STAMP)
                    + "_" + counter.incrementAndGet() + ".wav";
            Files.write(outputDir.resolve(name), wav);
        } catch (IOException e) {
            throw new VoiceException("离线语音写入失败：" + outputDir
                    + "。请检查 data 目录写权限；AI 回复仍会以文字显示，可继续会议。", e);
        }
        if (enablePlayback) {
            player.playPcm(pcm, PcmAudio.SAMPLE_RATE, onPlaybackStart);
        } else if (onPlaybackStart != null) {
            onPlaybackStart.run();
        }
    }

    @Override
    public boolean isSpeaking() {
        return enablePlayback && player.isSpeaking();
    }

    @Override
    public void stopPlayback() {
        player.stopPlayback();
    }

    @Override
    public void close() {
        player.close();
    }
}
