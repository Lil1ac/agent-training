package com.dify.infra.console.config;

import com.dify.infra.console.manager.DifyAuthManager;
import com.dify.infra.console.support.AuthRefreshedException;
import feign.Response;
import feign.codec.ErrorDecoder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class DifyFeignErrorDecoder implements ErrorDecoder {

    private final ErrorDecoder defaultDecoder = new ErrorDecoder.Default();

    @Autowired
    private DifyAuthManager authManager;

    @Override
    public Exception decode(String methodKey, Response response) {
        if (response.status() == 401) {
            log.warn("Feign request {} failed with 401 Unauthorized. Attempting to refresh auth info.", methodKey);
            try {
                // 同步刷新认证信息
                authManager.handleAuthExpired();
                // 抛出自定义异常，由 RetryOnAuthRefreshAspect 重新调用方法（新请求会带新 Cookie/CSRF）
                // 不使用 RetryableException，否则 Feign 会用同一份 Request 重试，仍带旧认证
                return new AuthRefreshedException("401 Unauthorized - Auth info refreshed, retry with new auth");
            } catch (Exception e) {
                log.error("Failed to refresh auth info during 401 handling.", e);
                // 如果刷新失败，降级为默认处理（抛出 FeignException.Unauthorized）
                return defaultDecoder.decode(methodKey, response);
            }
        }
        return defaultDecoder.decode(methodKey, response);
    }
}
