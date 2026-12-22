package com.simmeeting.voice;

import com.simmeeting.exception.VoiceException;

public interface VoiceInputSession {
    /**
     * 结束录音并等待最终识别文本；没有识别到内容或服务失败时抛出 VoiceException。
     */
    String finish() throws VoiceException;

    void cancel();
}
