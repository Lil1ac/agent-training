package com.dify.infra.console.support;

/**
 * 表示 Dify Console 认证已刷新，调用方应使用新认证重试一次。
 * 由 {@link com.dify.infra.console.config.DifyFeignErrorDecoder} 在 401 并刷新认证后抛出，
 * 用于触发 {@link RetryOnAuthRefreshAspect} 重新发起请求（新请求会带上最新 Cookie/CSRF）。
 * 不使用 Feign 的 RetryableException，避免 Feign 用同一份旧 Request 重试导致反复 401。
 */
public class AuthRefreshedException extends RuntimeException {

    public AuthRefreshedException(String message) {
        super(message);
    }

    public AuthRefreshedException(String message, Throwable cause) {
        super(message, cause);
    }
}
