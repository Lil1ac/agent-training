package com.agent.training.common.exception;

import lombok.Getter;

@Getter
public class DifyException extends RuntimeException {
    private final int code;
    private final String message;

    public DifyException(String message) {
        super(message);
        this.code = 500;
        this.message = message;
    }
    
    public DifyException(String code, String message) {
        super(message);
        this.code = Integer.parseInt(code); // Assuming code is numeric string, or handle default
        this.message = message;
    }

    public DifyException(int code, String message) {
        super(message);
        this.code = code;
        this.message = message;
    }
}
