package com.dify.infra.app.core;

/**
 * Dify 发布态应用（service-api）调用异常。
 * 用于承载 HTTP 状态码与错误响应体，便于上层做日志与错误分流。
 */
public class DifyAppApiException extends RuntimeException {

    private final int httpStatus;
    private final String responseBody;
    private final String requestPath;

    public DifyAppApiException(int httpStatus, String requestPath, String message, String responseBody, Throwable cause) {
        super(message, cause);
        this.httpStatus = httpStatus;
        this.requestPath = requestPath;
        this.responseBody = responseBody;
    }

    public DifyAppApiException(int httpStatus, String requestPath, String message, String responseBody) {
        super(message);
        this.httpStatus = httpStatus;
        this.requestPath = requestPath;
        this.responseBody = responseBody;
    }

    public int getHttpStatus() {
        return httpStatus;
    }

    public String getResponseBody() {
        return responseBody;
    }

    public String getRequestPath() {
        return requestPath;
    }
}

