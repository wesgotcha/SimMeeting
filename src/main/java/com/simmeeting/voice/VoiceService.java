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
    default void speak(String text, Role role) throws VoiceException {
        speak(text, role, null);
    }

    /**
     * @param onPlaybackStart 该条语音真正开始播放时回调（音频线程）；用于让 VOICE 气泡与播报同步显示。
     *                        可在合成成功后、音频入队前/后调用；播放被取消时不回调。
     */
    void speak(String text, Role role, Runnable onPlaybackStart) throws VoiceException;

    /**
     * 是否仍有排队或正在播放的语音。
     */
    boolean isSpeaking();

    void stopPlayback();

    @Override
    default void close() {
    }
}
