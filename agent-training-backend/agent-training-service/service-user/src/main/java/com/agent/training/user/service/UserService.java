package com.agent.training.user.service;

import com.agent.training.common.model.PageResult;
import com.agent.training.user.dto.UserDTO;
import com.agent.training.user.entity.User;
import com.agent.training.user.entity.ShuiShanUserInfo;
import com.baomidou.mybatisplus.extension.service.IService;

import java.util.UUID;

public interface UserService extends IService<User> {
    User register(User user);
    User login(String username, String password);

    /**
     * 教师端：分页查询用户列表，支持按角色、关键词筛选。返回不含密码的 DTO。
     */
    PageResult<UserDTO> listUsers(String role, String keyword, int page, int size);

    /**
     * 教师端：更新用户信息（如角色）。仅更新非空字段。
     */
    User updateUser(UUID id, com.agent.training.user.dto.UserDTO dto);

    /**
     * 根据水杉用户信息，获取或创建本地影子用户。
     * 首次登录时创建（联邦身份），后续登录时更新信息并返回已有用户。
     */
    User getOrCreateFederatedUser(ShuiShanUserInfo shuiShanUser);

    /**
     * 根据外部SSO ID查找本地用户
     */
    User findByExternalId(String externalId);
}
