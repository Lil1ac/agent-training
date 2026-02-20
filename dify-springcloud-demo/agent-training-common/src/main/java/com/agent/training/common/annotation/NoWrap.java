package com.agent.training.common.annotation;

import java.lang.annotation.*;

/**
 * 标记Controller方法或类，指示GlobalResponseAdvice跳过自动包装ApiResponse
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface NoWrap {
}
