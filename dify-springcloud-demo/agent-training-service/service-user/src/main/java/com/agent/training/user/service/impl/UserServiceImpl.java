package com.agent.training.user.service.impl;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.user.dto.UserDTO;
import com.agent.training.user.dto.UserListResponse;
import com.dify.infra.console.client.DifyAppClient;
import com.dify.infra.console.model.DifyApp;
import com.agent.training.user.entity.User;
import com.agent.training.user.mapper.UserMapper;
import com.agent.training.user.service.UserService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.util.DigestUtils;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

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
    public UserListResponse listUsers(String role, String keyword, int page, int size) {
        LambdaQueryWrapper<User> q = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(role)) {
            q.eq(User::getRole, role);
        }
        if (StringUtils.hasText(keyword)) {
            String k = keyword.trim();
            q.and(w -> w.like(User::getUsername, k).or().like(User::getEmail, k));
        }
        int safeSize = size <= 0 ? 20 : Math.min(size, 100);
        int safePage = page <= 0 ? 1 : page;
        Page<User> pageParam = new Page<>(safePage, safeSize);
        IPage<User> result = page(pageParam, q);
        List<UserDTO> dtoList = result.getRecords().stream()
                .map(this::toDTOWithoutPassword)
                .collect(Collectors.toList());
        return new UserListResponse(dtoList, result.getTotal());
    }

    @Override
    public User updateUser(UUID id, UserDTO dto) {
        User user = getById(id);
        if (user == null) {
            throw new BusinessException("user_not_found", "用户不存在: " + id);
        }
        if (StringUtils.hasText(dto.getRole())) {
            user.setRole(dto.getRole());
        }
        if (dto.getEmail() != null) {
            user.setEmail(dto.getEmail());
        }
        if (dto.getAvatar() != null) {
            user.setAvatar(dto.getAvatar());
        }
        updateById(user);
        return user;
    }

    private UserDTO toDTOWithoutPassword(User user) {
        UserDTO dto = new UserDTO();
        BeanUtils.copyProperties(user, dto);
        dto.setPassword(null);
        return dto;
    }

    @Override
    public String createDifyAppWithMode(UUID userId, String mode) {
        User user = this.getById(userId);
        if (user == null) {
            throw new BusinessException("user_not_found", "未找到用户 " + userId);
        }
        DifyApp appRequest = new DifyApp();
        appRequest.setMode(mode != null && !mode.isBlank() ? mode : "workflow");
        appRequest.setName("学生实验专属 App - " + user.getUsername());

        DifyApp created = difyAppClient.createApp(appRequest);
        if (created == null || created.getId() == null) {
            throw new BusinessException("dify_app_create_failed", "创建 Dify App 失败：返回信息为空或缺少 id");
        }
        return created.getId();
    }
}
