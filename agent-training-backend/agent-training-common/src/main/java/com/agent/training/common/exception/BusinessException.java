package com.agent.training.common.exception;

import lombok.Getter;

@Getter
public class BusinessException extends RuntimeException {
    private final int code;
    private final String message;

    public BusinessException(String message) {
        super(message);
        this.code = 500;
        this.message = message;
    }
    public BusinessException(int code, String message) {
        super(message);
        this.code = code;
        this.message = message;
    }
    public BusinessException(String codeStr, String message) {
        super(message);
        int c = 500;
        try {
            c = Integer.parseInt(codeStr);
        } catch (NumberFormatException e) {
            // ignore
        }
        this.code = c;
        this.message = message;
    }
}
