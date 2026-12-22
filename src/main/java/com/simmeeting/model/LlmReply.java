package com.simmeeting.model;

public record LlmReply(String content, String engine, boolean fallback, String notice) {
    public static LlmReply of(String content, String engine) {
        return new LlmReply(content, engine, false, null);
    }
}
