package com.agent.training.common.exception;

import com.agent.training.common.model.ApiResponse;
import lombok.extern.slf4j.Slf4j;
import org.apache.catalina.connector.ClientAbortException;
import org.slf4j.MDC;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestTimeoutException;
import jakarta.servlet.http.HttpServletResponse;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ApiResponse<Void> handleMethodNotSupported(HttpRequestMethodNotSupportedException e,
                                                      HttpServletResponse response) {
        // 已退役的写接口不能被兜底异常处理包装成 HTTP 200。
        response.setStatus(405);
        if (e.getSupportedMethods() != null) {
            response.setHeader("Allow", String.join(", ", e.getSupportedMethods()));
        }
        return ApiResponse.error(405, "该接口不支持此请求方法");
    }

    @ExceptionHandler(BusinessException.class)
    public ApiResponse<Void> handleBusinessException(BusinessException e, HttpServletResponse response) {
        // 显式标识的写冲突要让调用方与网关都能识别，同时保留旧数字业务码的响应约定。
        if (e.getCode() == 409 && e.getErrorCode() != null) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            response.setHeader("Cache-Control", "no-store");
            log.info("业务写入冲突 traceId={} errorCode={}", mdcTraceId(), e.getErrorCode());
            return ApiResponse.businessError(e.getCode(), e.getErrorCode(), e.getMessage());
        }
        // 认证/授权失败必须保留 HTTP 语义，网关和客户端不能把拒绝当成成功请求。
        if (e.getCode() == 401 || e.getCode() == 403) response.setStatus(e.getCode());
        log.error("业务异常 traceId={} httpCode={} errorCode={} msg={}",
                mdcTraceId(), e.getCode(), e.getErrorCode(), e.getMessage());
        if (e.getErrorCode() != null) {
            return ApiResponse.businessError(e.getCode(), e.getErrorCode(), e.getMessage());
        }
        return ApiResponse.error(e.getCode(), e.getMessage());
    }

    /**
     * SSE/SseEmitter 超时异常：响应已通过 SseEmitter 提交（text/event-stream），
     * 不应再尝试写 ApiResponse body，否则会报 HttpMessageNotWritableException。
     * 返回 null 告知 Spring 该异常已处理，不输出响应体。
     */
    @ExceptionHandler(AsyncRequestTimeoutException.class)
    public void handleAsyncRequestTimeout(AsyncRequestTimeoutException e) {
        log.warn("SSE 连接超时，已自动关闭 traceId={}", mdcTraceId());
    }

    /**
     * 客户端主动断开连接（如页面跳转、刷新、重复点击），无需输出响应体，不应视为系统错误。
     */
    @ExceptionHandler(ClientAbortException.class)
    public void handleClientAbort(ClientAbortException e) {
        log.warn("客户端断开连接 traceId={}", mdcTraceId());
    }

    @ExceptionHandler(Exception.class)
    public ApiResponse<Void> handleException(Exception e) {
        log.error("系统异常 traceId={}", mdcTraceId(), e);
        String detail = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
        return ApiResponse.error(500, "系统错误: " + detail);
    }

    private static String mdcTraceId() {
        String t = MDC.get("traceId");
        return t != null ? t : "-";
    }
}
