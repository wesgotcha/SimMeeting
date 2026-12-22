package com.simmeeting.exception;

public class LlmException extends TeamSimException {
    public enum Kind {
        CONFIG, UNAUTHORIZED, RATE_LIMIT, TIMEOUT, NETWORK, SERVER, BAD_RESPONSE, REQUEST
    }

    private final Kind kind;
    private final String briefReason;

    public LlmException(Kind kind, String briefReason, String displayMessage) {
        super("LLM_" + kind.name(), displayMessage);
        this.kind = kind;
        this.briefReason = briefReason;
    }

    public LlmException(Kind kind, String briefReason, String displayMessage, Throwable cause) {
        super("LLM_" + kind.name(), displayMessage, cause);
        this.kind = kind;
        this.briefReason = briefReason;
    }

    public Kind getKind() {
        return kind;
    }

    public String getBriefReason() {
        return briefReason;
    }
}
