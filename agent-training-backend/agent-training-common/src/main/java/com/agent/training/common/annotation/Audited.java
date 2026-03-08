package com.agent.training.common.annotation;

import java.lang.annotation.*;

/**
 * 标记需要记录操作审计的 Controller 方法。
 * 配合 AuditAspect 使用：方法成功返回后自动写入审计日志（操作人从请求头 X-User-Id 获取）。
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface Audited {

    /** 操作类型，如 update_user_role, publish_task, unpublish_task, export_report */
    String action();

    /** 目标 ID 对应的方法参数名（如 "id" 表示从 @PathVariable("id") 或 @RequestParam("id") 取） */
    String targetIdParam() default "";

    /** 审计摘要，可选；为空时使用 action 作为摘要 */
    String summary() default "";
}
