package com.simmeeting.exception;

public class AuthException extends TeamSimException {
    public AuthException(String message) {
        super("AUTH_ERROR", message);
    }

    public AuthException(String message, Throwable cause) {
        super("AUTH_ERROR", message, cause);
    }
}
