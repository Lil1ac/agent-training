package com.agent.training.user.controller;

import com.agent.training.common.annotation.Audited;
import com.agent.training.common.annotation.RequireAdmin;
import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.model.PageResult;
import com.agent.training.user.converter.UserConverter;
import com.agent.training.user.dto.UserDTO;
import com.agent.training.user.entity.User;
import com.agent.training.user.service.UserService;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin/users")
@RequireAdmin
@RequiredArgsConstructor
public class AdminUserController {

    private final UserService userService;
    private final UserConverter userConverter;

    @GetMapping
    public PageResult<UserDTO> listUsers(
            @RequestParam(value = "role", required = false) String role,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "size", defaultValue = "20") int size) {
        return userService.listUsers(role, keyword, page, size);
    }

    @GetMapping("/{id}")
    public UserDTO getUser(@PathVariable("id") UUID id) {
        return sanitize(userConverter.toDTO(userService.getById(id)));
    }

    @Audited(action = "admin_create_user", summary = "管理员创建用户")
    @PostMapping
    public UserDTO createUser(@RequestBody UserDTO dto) {
        if (dto == null || dto.getUsername() == null || dto.getUsername().isBlank()) {
            throw new BusinessException("bad_request", "用户名不能为空");
        }
        User user = userConverter.toEntity(dto);
        if (user.getRole() == null || user.getRole().isBlank()) {
            user.setRole("student");
        }
        userService.register(user);
        return sanitize(userConverter.toDTO(user));
    }

    @Audited(action = "admin_update_user", targetIdParam = "id", summary = "管理员更新用户")
    @PatchMapping("/{id}")
    public UserDTO updateUser(@PathVariable("id") UUID id, @RequestBody UserDTO dto) {
        return sanitize(userConverter.toDTO(userService.updateUser(id, dto)));
    }

    @Audited(action = "admin_delete_user", targetIdParam = "id", summary = "管理员软删除用户")
    @DeleteMapping("/{id}")
    public void deleteUser(@PathVariable("id") UUID id) {
        userService.removeById(id);
    }

    @Audited(action = "admin_batch_delete_user", summary = "管理员批量删除用户")
    @PostMapping("/batch-delete")
    public void batchDeleteUsers(@RequestBody List<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        userService.remove(new QueryWrapper<User>().in("id", ids));
    }

    private UserDTO sanitize(UserDTO dto) {
        if (dto != null) {
            dto.setPassword(null);
        }
        return dto;
    }
}
