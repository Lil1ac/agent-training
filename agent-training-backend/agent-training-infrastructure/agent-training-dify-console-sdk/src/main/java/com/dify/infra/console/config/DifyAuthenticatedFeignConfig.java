package com.dify.infra.console.config;

import com.dify.infra.console.manager.DifyAuthManager;
import org.springframework.context.annotation.Bean;

/** 只由需要 Console 登录态的 Feign 客户端注册，避免影响平台内部调用。 */
public class DifyAuthenticatedFeignConfig {
    @Bean
    public DifyFeignInterceptor difyFeignInterceptor(DifyAuthManager authManager) {
        return new DifyFeignInterceptor(authManager);
    }
}
