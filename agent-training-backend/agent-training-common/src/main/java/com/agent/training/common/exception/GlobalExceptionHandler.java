package com.agent.training.common.exception;

import com.agent.training.common.model.ApiResponse;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(BusinessException.class)
    public ApiResponse<Void> handleBusinessException(BusinessException e) {
        log.error("业务异常 traceId={} httpCode={} errorCode={} msg={}",
                mdcTraceId(), e.getCode(), e.getErrorCode(), e.getMessage());
        if (e.getErrorCode() != null) {
            return ApiResponse.businessError(e.getCode(), e.getErrorCode(), e.getMessage());
        }
        return ApiResponse.error(e.getCode(), e.getMessage());
    }

    @ExceptionHandler(Exception.class)
    public ApiResponse<Void> handleException(Exception e) {
        log.error("系统异常 traceId={}", mdcTraceId(), e);
        return ApiResponse.error(500, "系统错误: " + e.getMessage());
    }

    private static String mdcTraceId() {
        String t = MDC.get("traceId");
        return t != null ? t : "-";
    }
}
