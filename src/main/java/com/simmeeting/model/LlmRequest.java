package com.simmeeting.model;

import java.util.List;

/**
 * 一次 AI 角色发言请求。包含提示词所需的结构化上下文，Mock 实现也读取同一份上下文。
 */
public record LlmRequest(
        Role aiRole,
        Role userRole,
        MeetingTemplate template,
        String topic,
        int round,
        int targetRounds,
        List<Message> recentMessages,
        List<Role> aiParticipants,
        String userInput,
        String previousReply,
        String previousSpeakerName,
        boolean mustDisagree,
        boolean mentioned,
        String directive
) {
}
