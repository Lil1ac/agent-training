package com.agent.training.common.exception;

import lombok.Getter;

/**
 * 业务异常：{@link #getCode()} 为写入 {@link com.agent.training.common.model.ApiResponse#getCode()} 的 HTTP 语义状态（400/404/503 等）；
 * {@link #getErrorCode()} 为机器可读字符串（如 {@link PoolErrorCodes}），供前端与 Feign 对照；可为 null（如 Feign 透传仅数字码场景）。
 */
@Getter
public class BusinessException extends RuntimeException {

    private final int code;
    private final String errorCode;

    public BusinessException(String message) {
        super(message);
        this.code = 500;
        this.errorCode = null;
    }

    /** Feign 等场景：远端已解析好的数字状态码 */
    public BusinessException(int code, String message) {
        super(message);
        this.code = code;
        this.errorCode = null;
    }

    /** 语义错误码 + 文案：HTTP 状态由 {@link #semanticHttpStatus(String)} 推导 */
    public BusinessException(String errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
        this.code = semanticHttpStatus(errorCode);
    }

    private static int semanticHttpStatus(String errorCode) {
        if (errorCode == null) {
            return 400;
        }
        if (errorCode.contains("not_found")) {
            return 404;
        }
        if (PoolErrorCodes.WORKFLOW_POOL_EXHAUSTED.equals(errorCode)
                || PoolErrorCodes.APP_POOL_QUEUED.equals(errorCode)
                || PoolErrorCodes.APP_POOL_UNAVAILABLE.equals(errorCode)) {
            return 503;
        }
        return 400;
    }
}
