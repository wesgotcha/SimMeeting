package com.simmeeting.exception;

public class VoiceException extends TeamSimException {
    public VoiceException(String message) {
        super("VOICE_ERROR", message);
    }

    public VoiceException(String message, Throwable cause) {
        super("VOICE_ERROR", message, cause);
    }
}
