package com.agent.training.user.service;

import com.agent.training.user.entity.User;
import com.baomidou.mybatisplus.extension.service.IService;

public interface UserService extends IService<User> {
    User register(User user);
    User login(String username, String password);

    /**
     * 按指定模式创建 Dify App（如用于 App 池初始化）。
     *
     * @param userId 用户ID（用于生成应用名称）
     * @param mode   Dify 应用模式，如 "workflow"、"advanced-chat"
     * @return 新创建的 Dify App ID
     */
    String createDifyAppWithMode(java.util.UUID userId, String mode);
}
