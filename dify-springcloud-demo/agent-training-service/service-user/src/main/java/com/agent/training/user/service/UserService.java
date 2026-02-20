package com.agent.training.user.service;

import com.agent.training.user.entity.User;
import com.baomidou.mybatisplus.extension.service.IService;

public interface UserService extends IService<User> {
    User register(User user);
    User login(String username, String password);

    /**
     * 确保学生已绑定专属 Dify App。
     * 若未绑定则自动创建并写回到 users.dify_app_id。
     *
     * @param userId 学生ID
     * @return 更新后的用户实体
     */
    User ensureDifyApp(java.util.UUID userId);
}
