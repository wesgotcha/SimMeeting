package com.simmeeting.exception;

public class ValidationException extends TeamSimException {
    public ValidationException(String message) {
        super("VALIDATION_ERROR", message);
    }
}
