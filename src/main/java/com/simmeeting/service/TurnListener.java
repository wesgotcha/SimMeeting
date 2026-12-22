package com.simmeeting.service;

import com.simmeeting.model.Message;
import com.simmeeting.model.MessageType;
import com.simmeeting.model.Role;

/**
 * 会议进行中的回调。processTurn 在工作线程执行，UI 实现需自行切回 EDT。
 */
public interface TurnListener {
    void onUserMessage(Message message);

    /**
     * 在 AI 回复落库前决定其传递方式（TEXT/VOICE）。UI 可在此合成并播放语音；失败时应返回 TEXT。
     */
    default MessageType chooseAiDeliveryType(Role aiRole, String content, int round) {
        return MessageType.TEXT;
    }

    void onAiMessage(Message message, Role aiRole);

    default void onNotice(String notice) {
    }

    TurnListener NOOP = new TurnListener() {
        @Override
        public void onUserMessage(Message message) {
        }

        @Override
        public void onAiMessage(Message message, Role aiRole) {
        }
    };
}
