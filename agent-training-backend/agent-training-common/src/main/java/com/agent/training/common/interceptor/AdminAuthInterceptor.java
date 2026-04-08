package com.agent.training.common.interceptor;

import com.agent.training.common.annotation.RequireAdmin;
import com.agent.training.common.constant.RoleConstants;
import com.agent.training.common.exception.BusinessException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 管理员权限拦截器
 * 检查请求用户是否为管理员
 */
public class AdminAuthInterceptor implements HandlerInterceptor {

    /**
     * 从请求头中获取用户角色的属性名
     */
    public static final String HEADER_USER_ROLE = "X-User-Role";

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod)) {
            return true;
        }

        HandlerMethod handlerMethod = (HandlerMethod) handler;

        // 检查类或方法上是否有 @RequireAdmin 注解
        boolean requireAdmin = handlerMethod.getMethodAnnotation(RequireAdmin.class) != null
                || handlerMethod.getBeanType().getAnnotation(RequireAdmin.class) != null;

        if (!requireAdmin) {
            return true;
        }

        // 需要管理员权限，检查用户角色
        String userRole = request.getHeader(HEADER_USER_ROLE);

        // 如果没有角色头，尝试从 X-User-Id 推断（兼容旧逻辑）
        // 实际生产环境应该通过网关统一鉴权
        if (userRole == null || userRole.isBlank()) {
            // 暂时放行，由网关层处理
            // 或者抛出异常要求提供角色信息
            throw new BusinessException("403", "需要管理员权限，缺少角色信息");
        }

        if (!RoleConstants.isAdmin(userRole)) {
            throw new BusinessException("403", "需要管理员权限");
        }

        return true;
    }
}
