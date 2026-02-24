package com.dify.infra.console.config;

import com.dify.infra.console.manager.DifyAuthManager;
import feign.Response;
import feign.RetryableException;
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
                // 抛出 RetryableException 触发重试
                // 参数：message, httpMethod, date, cause
                return new RetryableException(
                        response.status(),
                        "401 Unauthorized - Auth info refreshed",
                        response.request().httpMethod(),
                        (java.util.Date) null,
                        response.request()
                );
            } catch (Exception e) {
                log.error("Failed to refresh auth info during 401 handling.", e);
                // 如果刷新失败，降级为默认处理（抛出 FeignException.Unauthorized）
                return defaultDecoder.decode(methodKey, response);
            }
        }
        return defaultDecoder.decode(methodKey, response);
    }
}
