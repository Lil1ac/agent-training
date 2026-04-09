package com.agent.training.user.service.impl;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.agent.training.common.exception.BusinessException;
import com.agent.training.user.dto.UserDTO;
import com.agent.training.user.dto.UserListResponse;
import com.agent.training.user.entity.User;
import com.agent.training.user.entity.ShuiShanUserInfo;
import com.agent.training.user.mapper.UserMapper;
import com.agent.training.user.service.UserService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.DigestUtils;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class UserServiceImpl extends ServiceImpl<UserMapper, User> implements UserService {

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
        if (StrUtil.isNotBlank(role)) {
            q.eq(User::getRole, role);
        }
        if (StrUtil.isNotBlank(keyword)) {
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
        if (StrUtil.isNotBlank(dto.getRole())) {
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
        dto.setId(user.getId());
        dto.setUsername(user.getUsername());
        dto.setEmail(user.getEmail());
        dto.setAvatar(user.getAvatar());
        dto.setRole(user.getRole());
        dto.setCreatedAt(user.getCreatedAt());
        dto.setUpdatedAt(user.getUpdatedAt());
        dto.setExternalId(user.getExternalId());
        dto.setExternalType(user.getExternalType());
        // never expose password
        return dto;
    }

    @Override
    public User getOrCreateFederatedUser(ShuiShanUserInfo shuiShanUser) {
        if (shuiShanUser == null || StrUtil.isBlank(shuiShanUser.getId())) {
            throw new BusinessException("invalid_sso_user", "无效的SSO用户信息");
        }
        // 1. 尝试通过 external_id 查找已有影子用户
        User existing = findByExternalId(shuiShanUser.getId());
        if (existing != null) {
            // 更新外部用户信息的最新状态
            existing.setUsername(shuiShanUser.getUsername());
            existing.setExternalType("shui_shan");
            existing.setAvatar(shuiShanUser.getAvatar());
            existing.setEmail(shuiShanUser.getEmail());
            existing.setExternalInfo(JSONUtil.toJsonStr(shuiShanUser));
            this.updateById(existing);
            return existing;
        }
        // 2. 首次登录：创建影子用户
        User newUser = new User();
        newUser.setUsername(shuiShanUser.getUsername());
        newUser.setPassword(""); // 联邦用户无本地密码，设空字符串满足 NOT NULL 约束
        newUser.setEmail(shuiShanUser.getEmail());
        newUser.setAvatar(shuiShanUser.getAvatar());
        newUser.setRole(determineRole(shuiShanUser));
        newUser.setExternalId(shuiShanUser.getId());
        newUser.setExternalType("shui_shan");
        newUser.setExternalInfo(JSONUtil.toJsonStr(shuiShanUser));
        this.save(newUser);
        return newUser;
    }

    @Override
    public User findByExternalId(String externalId) {
        if (StrUtil.isBlank(externalId)) {
            return null;
        }
        return this.getOne(new LambdaQueryWrapper<User>()
                .eq(User::getExternalId, externalId)
                .eq(User::getExternalType, "shui_shan"));
    }

    private String determineRole(ShuiShanUserInfo shuiShanUser) {
        // 根据水杉用户角色判断本地角色：sysRoles含admin→admin，否则→user
        if (shuiShanUser.getSysRoles() == null) {
            return "USER";
        }
        boolean isAdmin = shuiShanUser.getSysRoles().stream()
                .anyMatch(r -> "admin".equalsIgnoreCase(r.getCode()));
        return isAdmin ? "ADMIN" : "USER";
    }
}
