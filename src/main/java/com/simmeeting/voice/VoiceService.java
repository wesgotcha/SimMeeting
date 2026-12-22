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
     * 合成并按调用顺序排队播放 AI 角色语音（不会打断前一条）。
     * 合成或音频输出设备不可用时抛出 VoiceException，调用方应退回文字。
     */
    void speak(String text, Role role) throws VoiceException;

    /**
     * 是否仍有排队或正在播放的语音。
     */
    boolean isSpeaking();

    void stopPlayback();

    @Override
    default void close() {
    }
}
