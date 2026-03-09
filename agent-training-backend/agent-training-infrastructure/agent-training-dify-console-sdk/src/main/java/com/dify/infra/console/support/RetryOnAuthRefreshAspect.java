package com.dify.infra.console.support;

import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * 对标注了 @RetryOnAuthRefresh 的类/方法：若抛出 AuthRefreshedException（或包装了它的 RuntimeException），
 * 则自动用新认证再调用一次方法（新请求会带上最新 Cookie/CSRF）。
 */
@Slf4j
@Aspect
@Component
@Order(1)
public class RetryOnAuthRefreshAspect {

    @Around("@within(com.dify.infra.console.support.RetryOnAuthRefresh) || @annotation(com.dify.infra.console.support.RetryOnAuthRefresh)")
    public Object around(ProceedingJoinPoint pjp) throws Throwable {
        try {
            return pjp.proceed();
        } catch (Exception e) {
            if (isAuthRefreshedException(e)) {
                log.info("认证已刷新，使用新认证重试一次: {}.{}", pjp.getTarget().getClass().getSimpleName(), pjp.getSignature().getName());
                return pjp.proceed();
            }
            throw e;
        }
    }

    private static boolean isAuthRefreshedException(Throwable e) {
        if (e instanceof AuthRefreshedException) {
            return true;
        }
        return e instanceof RuntimeException && e.getCause() instanceof AuthRefreshedException;
    }
}
