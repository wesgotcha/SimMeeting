package com.simmeeting.voice;

import com.simmeeting.exception.VoiceException;
import com.simmeeting.model.Role;

import java.util.function.Consumer;

/**
 * Strategy 模式：语音服务接口。云实现 DoubaoVoiceService，文件实现 FileVoiceService。
 */
public interface VoiceService extends AutoCloseable {
    String providerName();

    boolean isCloud();

    /**
     * 连接语音识别并开始采集麦克风；partialListener 会收到流式中间结果（可能来自后台线程）。
     */
    VoiceInputSession startInput(Consumer<String> partialListener) throws VoiceException;

    /**
     * 合成并播放 AI 角色语音。合成或音频输出设备失败时抛出 VoiceException，调用方应退回文字。
     */
    void speak(String text, Role role) throws VoiceException;

    void stopPlayback();

    @Override
    default void close() {
    }
}
