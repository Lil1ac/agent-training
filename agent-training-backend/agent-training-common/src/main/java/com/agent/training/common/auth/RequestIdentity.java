package com.agent.training.common.auth;

import com.agent.training.common.constant.RoleConstants;
import com.agent.training.common.exception.BusinessException;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.UUID;

/** 每次请求验证后的身份。业务层不能从请求参数或未经验证的头推断权限。 */
public record RequestIdentity(UUID userId, String role, String serviceName) {
    public static final String ATTRIBUTE = RequestIdentity.class.getName();

    public static RequestIdentity current() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes
                && attributes.getRequest().getAttribute(ATTRIBUTE) instanceof RequestIdentity identity) {
            return identity;
        }
        throw new BusinessException(401, "请先登录");
    }

    public boolean isService() {
        return serviceName != null;
    }

    public boolean isTeacher() {
        return RoleConstants.isTeacher(role);
    }

    public boolean isAdmin() {
        return RoleConstants.isAdmin(role);
    }

    /** 学生写操作始终属于当前用户；兼容旧客户端的 userId，但不信任它。 */
    public UUID self(UUID requestedUserId) {
        if (userId == null) throw new BusinessException(401, "需要用户身份");
        if (requestedUserId != null && !userId.equals(requestedUserId)) {
            throw new BusinessException(403, "不能操作其他用户的数据");
        }
        return userId;
    }

    /** 教师可按学生筛选教学记录，学生即使省略筛选条件也只能读自己。 */
    public UUID readableUser(UUID requestedUserId) {
        return isTeacher() ? requestedUserId : self(requestedUserId);
    }

    public void requireReadable(UUID ownerId) {
        if (isService() || isTeacher()) return;
        if (ownerId == null) throw new BusinessException(403, "资源没有可验证的拥有者");
        self(ownerId);
    }

    public void requireOwner(UUID ownerId) {
        if (ownerId == null) throw new BusinessException(403, "资源没有可验证的拥有者");
        if (!isAdmin()) self(ownerId);
    }
}
