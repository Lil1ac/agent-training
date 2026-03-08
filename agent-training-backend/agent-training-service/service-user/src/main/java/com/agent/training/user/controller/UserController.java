package com.agent.training.user.controller;

import com.agent.training.user.entity.User;
import com.agent.training.common.annotation.Audited;
import com.agent.training.common.exception.BusinessException;
import com.agent.training.user.dto.UserDTO;
import com.agent.training.user.dto.UserListResponse;
import com.agent.training.user.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;
import org.springframework.beans.BeanUtils;

import java.util.UUID;

@Slf4j
@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    /**
     * 教师端：分页查询用户列表，支持按角色、关键词筛选。返回不含密码。
     */
    @GetMapping
    public UserListResponse listUsers(
            @RequestParam(value = "role", required = false) String role,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "size", defaultValue = "20") int size) {
        return userService.listUsers(role, keyword, page, size);
    }

    @PostMapping("/register")
    public UserDTO register(@RequestBody UserDTO userDTO) {
        // 简单校验
        if (userDTO.getUsername() == null || userDTO.getPassword() == null) {
            throw new BusinessException("400", "用户名和密码不能为空");
        }
        User user = toEntity(userDTO);
        userService.register(user);
        return toDTO(user);
    }

    @PostMapping("/login")
    public UserDTO login(@RequestBody UserDTO userDTO) {
        User loggedInUser = userService.login(userDTO.getUsername(), userDTO.getPassword());
        if (loggedInUser != null) {
            return toDTO(loggedInUser);
        }
        throw new BusinessException("401", "凭证无效");
    }

    @GetMapping("/{id}")
    public UserDTO getUser(@PathVariable("id") UUID id) {
        User user = userService.getById(id);
        UserDTO dto = toDTO(user);
        if (dto != null) {
            dto.setPassword(null);
        }
        return dto;
    }

    /**
     * 教师端：更新用户信息（如角色）。仅更新非空字段。请求头 X-User-Id 为操作人，由 AOP 写审计。
     */
    @Audited(action = "update_user_role", targetIdParam = "id", summary = "更新用户信息")
    @PatchMapping("/{id}")
    public UserDTO updateUser(
            @PathVariable("id") UUID id,
            @RequestBody UserDTO dto) {
        User user = userService.updateUser(id, dto);
        UserDTO result = toDTO(user);
        if (result != null) {
            result.setPassword(null);
        }
        return result;
    }

    private UserDTO toDTO(User user) {
        if (user == null) {
            return null;
        }
        UserDTO dto = new UserDTO();
        BeanUtils.copyProperties(user, dto);
        return dto;
    }

    private User toEntity(UserDTO dto) {
        if (dto == null) {
            return null;
        }
        User user = new User();
        BeanUtils.copyProperties(dto, user);
        return user;
    }
}
