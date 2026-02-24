package com.dify.infra.console.config;

import com.dify.infra.console.manager.DifyAuthManager;
import feign.RequestInterceptor;
import feign.RequestTemplate;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class DifyFeignInterceptor implements RequestInterceptor {

    @Autowired
    private DifyAuthManager authManager;

    @Override
    public void apply(RequestTemplate template) {
        // 避免死循环：如果是登录接口，不进行拦截
        if (template.url().contains("/login")) {
            return;
        }

        // 使用 Manager 获取认证信息，如果不存在会自动触发登录
        String cookie = authManager.getAuthCookie();
        String csrfToken = authManager.getCsrfToken();

        log.info("获取到的认证信息 - Cookie: {}, CSRF Token: {}", cookie != null ? "***" : "null", csrfToken != null ? "***" : "null");
        //log.info("获取到的认证信息 - Cookie: {}, CSRF Token: {}", cookie , csrfToken);
        // 注入请求头
        if (cookie != null) {
            template.header("Cookie", cookie);
        }
        if (csrfToken != null) {
            template.header("X-CSRF-Token", csrfToken);
        }
    }
}
