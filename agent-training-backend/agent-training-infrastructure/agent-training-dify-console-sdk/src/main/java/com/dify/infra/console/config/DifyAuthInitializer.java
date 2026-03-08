package com.dify.infra.console.config;

import com.dify.infra.console.manager.DifyAuthManager;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * 应用启动时预取 Dify Console 认证信息，避免首次调用 Console API 时因未先获取 token 而 401。
 * 使用 ApplicationRunner 在应用就绪后执行，失败仅打日志不阻塞启动。
 */
@Slf4j
@Component
@Order(1)
public class DifyAuthInitializer implements ApplicationRunner {

    @Autowired
    private DifyAuthManager difyAuthManager;

    @Override
    public void run(ApplicationArguments args) {
        try {
            log.info("预取 Dify Console 认证信息...");
            difyAuthManager.getAuthCookie();
            difyAuthManager.getCsrfToken();
            log.info("Dify Console 认证信息预取完成");
        } catch (Exception e) {
            log.warn("预取 Dify Console 认证失败，首次调用 Console API 时将按需登录: {}", e.getMessage());
        }
    }
}
