package com.agent.training.user.controller;

import com.agent.training.user.entity.User;
import com.agent.training.common.annotation.Audited;
import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.utils.JwtUtils;
import com.agent.training.common.utils.JwtUtils.TokenPair;
import com.agent.training.user.dto.SsoLoginResponse;
import com.agent.training.user.dto.UserDTO;
import com.agent.training.user.dto.UserListResponse;
import com.agent.training.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;
import org.springframework.beans.BeanUtils;

import java.util.UUID;

@Slf4j
@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
@Tag(name = "用户管理", description = "用户CRUD与登录")
public class UserController {

    private final UserService userService;
    private final JwtUtils jwtUtils;

    /**
     * 教师端：分页查询用户列表，支持按角色、关键词筛选。返回不含密码。
     */
    @Operation(summary = "获取用户列表（分页）")
    @GetMapping
    public UserListResponse listUsers(
            @RequestParam(value = "role", required = false) String role,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "size", defaultValue = "20") int size) {
        return userService.listUsers(role, keyword, page, size);
    }

    @Operation(summary = "注册用户")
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

    @Operation(summary = "用户登录")
    @PostMapping("/login")
    public SsoLoginResponse login(@RequestBody UserDTO userDTO) {
        log.info("Received login request for username: {}", userDTO.getUsername());
        User loggedInUser = userService.login(userDTO.getUsername(), userDTO.getPassword());
        if (loggedInUser == null) {
            throw new BusinessException("invalid_credentials", "用户名或密码错误");
        }
        TokenPair tokenPair = jwtUtils.generateTokenPair(
                loggedInUser.getId(),
                loggedInUser.getUsername(),
                loggedInUser.getRole()
        );
        return new SsoLoginResponse(
                tokenPair.accessToken(),
                tokenPair.refreshToken(),
                loggedInUser.getId(),
                loggedInUser.getUsername(),
                loggedInUser.getRole(),
                loggedInUser.getExternalId(),
                loggedInUser.getExternalType()
        );
    }

    @Operation(summary = "根据ID获取用户")
    @GetMapping("/{id}")
    public UserDTO getUser(@PathVariable("id") UUID id) {
        User user = userService.getById(id);
        return toDTO(user);
    }

    /**
     * 教师端：更新用户信息（如角色）。仅更新非空字段。请求头 X-User-Id 为操作人，由 AOP 写审计。
     */
    @Audited(action = "update_user_role", targetIdParam = "id", summary = "更新用户信息")
    @Operation(summary = "更新用户信息")
    @PatchMapping("/{id}")
    public UserDTO updateUser(
            @PathVariable("id") UUID id,
            @RequestBody UserDTO dto) {
        User user = userService.updateUser(id, dto);
        return toDTO(user);
    }

    private UserDTO toDTO(User user) {
        if (user == null) {
            return null;
        }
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

    private User toEntity(UserDTO dto) {
        if (dto == null) {
            return null;
        }
        User user = new User();
        BeanUtils.copyProperties(dto, user);
        return user;
    }
}
