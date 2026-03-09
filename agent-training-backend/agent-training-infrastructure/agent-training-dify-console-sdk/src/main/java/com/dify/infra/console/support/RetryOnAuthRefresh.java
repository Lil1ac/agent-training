package com.dify.infra.console.support;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标注在类或方法上：当 Feign 因 401 触发认证刷新并抛出 {@link AuthRefreshedException} 时，
 * 由 {@link RetryOnAuthRefreshAspect} 自动用新认证再调用一次。类级别标注时，对该类所有 public 方法生效。
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
public @interface RetryOnAuthRefresh {
}
