package com.agent.training.user.service;

import com.agent.training.user.dto.UserListResponse;
import com.agent.training.user.entity.User;
import com.baomidou.mybatisplus.extension.service.IService;

import java.util.UUID;

public interface UserService extends IService<User> {
    User register(User user);
    User login(String username, String password);

    /**
     * 教师端：分页查询用户列表，支持按角色、关键词筛选。返回不含密码的 DTO。
     */
    UserListResponse listUsers(String role, String keyword, int page, int size);

    /**
     * 教师端：更新用户信息（如角色）。仅更新非空字段。
     */
    User updateUser(UUID id, com.agent.training.user.dto.UserDTO dto);

    /**
     * 按指定模式创建 Dify App（如用于 App 池初始化）。
     *
     * @param userId 用户ID（用于生成应用名称）
     * @param mode   Dify 应用模式，如 "workflow"、"advanced-chat"
     * @return 新创建的 Dify App ID
     */
    String createDifyAppWithMode(UUID userId, String mode);
}
