package com.agent.training.common.constant;

/**
 * 用户角色常量
 */
public final class RoleConstants {

    private RoleConstants() {
    }

    /** 学生角色 */
    public static final String ROLE_STUDENT = "student";

    /** 教师角色 */
    public static final String ROLE_TEACHER = "teacher";

    /** 管理员角色 */
    public static final String ROLE_ADMIN = "admin";

    /**
     * 检查是否为管理员
     */
    public static boolean isAdmin(String role) {
        return ROLE_ADMIN.equalsIgnoreCase(role);
    }

    /**
     * 检查是否为教师（包含管理员）
     */
    public static boolean isTeacher(String role) {
        return ROLE_TEACHER.equalsIgnoreCase(role) || ROLE_ADMIN.equalsIgnoreCase(role);
    }
}
