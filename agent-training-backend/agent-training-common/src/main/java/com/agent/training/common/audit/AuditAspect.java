package com.agent.training.common.audit;

import com.agent.training.common.annotation.Audited;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.AfterReturning;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.UUID;

/**
 * 对标注了 @Audited 的 Controller 方法在成功返回后自动写入操作审计。
 * 操作人从请求头 X-User-Id 获取，目标 ID 从方法参数名解析。
 */
@Slf4j
@Aspect
@Component
@Order(100)
public class AuditAspect {

    @Autowired(required = false)
    private AuditRecorder auditRecorder;

    @AfterReturning(value = "@annotation(audited)", returning = "result")
    public void afterReturning(JoinPoint joinPoint, Audited audited, Object result) {
        if (auditRecorder == null) {
            return;
        }
        try {
            HttpServletRequest request = getRequest();
            UUID operatorId = parseOperatorId(request);
            String action = audited.action();
            String targetId = resolveTargetId(joinPoint, audited.targetIdParam());
            String summary = audited.summary() != null && !audited.summary().isBlank()
                    ? audited.summary()
                    : action;
            String ip = request != null ? getClientIp(request) : "";
            auditRecorder.record(operatorId, action, targetId, summary, ip);
        } catch (Exception e) {
            log.warn("记录操作审计失败: action={}, error={}", audited.action(), e.getMessage());
        }
    }

    private HttpServletRequest getRequest() {
        ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        return attrs != null ? attrs.getRequest() : null;
    }

    private UUID parseOperatorId(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        String value = request.getHeader("X-User-Id");
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(value.trim());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private String resolveTargetId(JoinPoint joinPoint, String targetIdParam) {
        if (targetIdParam == null || targetIdParam.isBlank()) {
            return "";
        }
        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        String[] names = signature.getParameterNames();
        Object[] args = joinPoint.getArgs();
        if (names == null || args == null || names.length != args.length) {
            return "";
        }
        for (int i = 0; i < names.length; i++) {
            if (targetIdParam.equals(names[i]) && args[i] != null) {
                return args[i].toString();
            }
        }
        return "";
    }

    private String getClientIp(HttpServletRequest request) {
        String xff = request.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            int comma = xff.indexOf(',');
            return comma > 0 ? xff.substring(0, comma).trim() : xff.trim();
        }
        String remote = request.getRemoteAddr();
        return remote != null ? remote : "";
    }
}
