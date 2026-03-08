package com.dify.infra.console.support;

import feign.RetryableException;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * 对标注了 @RetryOnAuthRefresh 的类/方法：若抛出「认证已刷新」的 RetryableException，则自动重试一次。
 */
@Slf4j
@Aspect
@Component
@Order(1)
public class RetryOnAuthRefreshAspect {

    private static final String AUTH_REFRESHED_MSG = "Auth info refreshed";

    @Around("@within(com.dify.infra.console.support.RetryOnAuthRefresh) || @annotation(com.dify.infra.console.support.RetryOnAuthRefresh)")
    public Object around(ProceedingJoinPoint pjp) throws Throwable {
        try {
            return pjp.proceed();
        } catch (Exception e) {
            if (e instanceof RetryableException && e.getMessage() != null && e.getMessage().contains(AUTH_REFRESHED_MSG)) {
                log.info("认证已刷新，重试一次请求: {}.{}", pjp.getTarget().getClass().getSimpleName(), pjp.getSignature().getName());
                return pjp.proceed();
            }
            throw e;
        }
    }
}
