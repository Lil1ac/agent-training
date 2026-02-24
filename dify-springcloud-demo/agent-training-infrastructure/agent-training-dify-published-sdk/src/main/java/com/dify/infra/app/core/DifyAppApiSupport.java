package com.dify.infra.app.core;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

/**
 * Dify service-api 通用请求支撑类：
 * - 统一错误处理（读取错误响应体）
 * - 统一日志（中文，且不输出敏感 key）
 */
@Slf4j
public abstract class DifyAppApiSupport {

    protected static final int ERROR_BODY_LOG_LIMIT = 2000;

    protected final WebClient webClient;

    protected DifyAppApiSupport(WebClient webClient) {
        this.webClient = webClient;
    }

    protected Mono<? extends Throwable> toApiException(String requestPath, HttpStatusCode status, Mono<String> bodyMono) {
        return bodyMono
                .defaultIfEmpty("")
                .map(body -> truncate(body, ERROR_BODY_LOG_LIMIT))
                .flatMap(truncated -> {
                    log.error("Dify service-api 返回错误: path={}, status={}, body={}", requestPath, status.value(), truncated);
                    return Mono.error(new DifyAppApiException(
                            status.value(),
                            requestPath,
                            "Dify service-api 调用失败: HTTP " + status.value(),
                            truncated
                    ));
                });
    }

    protected String truncate(String str, int limit) {
        if (str == null || str.length() <= limit) {
            return str;
        }
        return str.substring(0, limit) + "...(truncated)";
    }
}
