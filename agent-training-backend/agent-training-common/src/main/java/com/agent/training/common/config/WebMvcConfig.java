package com.agent.training.common.config;

import com.agent.training.common.interceptor.AdminAuthInterceptor;
import com.agent.training.common.interceptor.RequestAuthenticationInterceptor;
import com.agent.training.common.utils.JwtUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * WebMvc 全局配置
 * 先认证用户/服务身份，再校验 @RequireAdmin 和 @RequireTeacher 角色要求。
 */
@Configuration
@RequiredArgsConstructor
public class WebMvcConfig implements WebMvcConfigurer {
    private final JwtUtils jwt;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new RequestAuthenticationInterceptor(jwt))
                .addPathPatterns("/api/**", "/internal/**");
        registry.addInterceptor(new AdminAuthInterceptor())
                .addPathPatterns("/**");
    }
}
