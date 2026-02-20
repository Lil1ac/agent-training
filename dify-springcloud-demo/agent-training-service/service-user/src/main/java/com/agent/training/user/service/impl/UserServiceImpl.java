package com.agent.training.user.service.impl;

import com.agent.training.common.exception.BusinessException;
import com.dify.infra.console.client.DifyAppClient;
import com.dify.infra.console.model.DifyApp;
import com.agent.training.user.entity.User;
import com.agent.training.user.mapper.UserMapper;
import com.agent.training.user.service.UserService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.DigestUtils;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class UserServiceImpl extends ServiceImpl<UserMapper, User> implements UserService {

    private final DifyAppClient difyAppClient;

    @Override
    public User register(User user) {
        // 简单加密，实际生产应使用 BCrypt 等
        if (user.getPassword() != null) {
            user.setPassword(DigestUtils.md5DigestAsHex(user.getPassword().getBytes(StandardCharsets.UTF_8)));
        }
        this.save(user);
        return user;
    }

    @Override
    public User login(String username, String password) {
        String encryptedPassword = DigestUtils.md5DigestAsHex(password.getBytes(StandardCharsets.UTF_8));
        return this.getOne(new LambdaQueryWrapper<User>()
                .eq(User::getUsername, username)
                .eq(User::getPassword, encryptedPassword));
    }

    @Override
    public User ensureDifyApp(UUID userId) {
        User user = this.getById(userId);
        if (user == null) {
            throw new BusinessException("user_not_found", "未找到用户 " + userId);
        }
        if (user.getDifyAppId() != null && !user.getDifyAppId().isBlank()) {
            return user;
        }

        DifyApp appRequest = new DifyApp();
        appRequest.setMode("workflow");
        appRequest.setName("学生实验专属 App - " + user.getUsername());

        DifyApp created = difyAppClient.createApp(appRequest);
        if (created == null || created.getId() == null) {
            throw new BusinessException("dify_app_create_failed", "创建 Dify App 失败：返回信息为空或缺少 id");
        }

        user.setDifyAppId(created.getId());
        this.updateById(user);
        return user;
    }
}
