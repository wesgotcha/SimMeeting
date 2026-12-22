package com.simmeeting.exception;

/**
 * 项目统一异常基类。message 必须同时说明“发生了什么”和“可以怎么做”。
 */
public class TeamSimException extends Exception {
    private final String code;

    public TeamSimException(String code, String message) {
        super(message);
        this.code = code;
    }

    public TeamSimException(String code, String message, Throwable cause) {
        super(message, cause);
        this.code = code;
    }

    public String getCode() {
        return code;
    }

    public String getDisplayMessage() {
        return getMessage();
    }
}
