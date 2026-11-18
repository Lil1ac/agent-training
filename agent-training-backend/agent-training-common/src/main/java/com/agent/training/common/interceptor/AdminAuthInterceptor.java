package com.agent.training.common.interceptor;

import com.agent.training.common.annotation.RequireAdmin;
import com.agent.training.common.annotation.RequireTeacher;
import com.agent.training.common.auth.RequestIdentity;
import com.agent.training.common.constant.RoleConstants;
import com.agent.training.common.exception.BusinessException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 管理入口的角色检查，只使用身份拦截器已验证的访问令牌角色。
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

        boolean requireTeacher = handlerMethod.getMethodAnnotation(RequireTeacher.class) != null
                || handlerMethod.getBeanType().getAnnotation(RequireTeacher.class) != null;
        if (!requireAdmin && !requireTeacher) {
            return true;
        }

        // 不信任客户端提交的角色头，也不将内部服务身份提升为管理员。
        String userRole = request.getAttribute(RequestIdentity.ATTRIBUTE) instanceof RequestIdentity identity
                ? identity.role() : null;

        if (userRole == null || userRole.isBlank()) {
            throw new BusinessException(403, "缺少已验证的用户角色");
        }

        if (requireAdmin ? !RoleConstants.isAdmin(userRole) : !RoleConstants.isTeacher(userRole)) {
            throw new BusinessException(403, requireAdmin ? "需要管理员权限" : "需要教师权限");
        }

        return true;
    }
}
