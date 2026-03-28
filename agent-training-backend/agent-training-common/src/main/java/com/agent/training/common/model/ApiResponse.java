package com.agent.training.common.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ApiResponse<T> {
    private int code;
    private String status;
    private String message;
    private T data;
    /** 业务错误时携带机器可读 code，与前端 {@code error.code} 对齐 */
    private ErrorPayload error;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ErrorPayload {
        private String code;
        private String message;
    }

    public static <T> ApiResponse<T> success(T data) {
        return new ApiResponse<>(200, "success", "Success", data, null);
    }

    public static <T> ApiResponse<T> success() {
        return new ApiResponse<>(200, "success", "Success", null, null);
    }

    public static <T> ApiResponse<T> error(int code, String message) {
        return new ApiResponse<>(code, "error", message, null, null);
    }

    public static <T> ApiResponse<T> businessError(int httpCode, String errorCode, String message) {
        return new ApiResponse<>(httpCode, "error", message, null, new ErrorPayload(errorCode, message));
    }
}
