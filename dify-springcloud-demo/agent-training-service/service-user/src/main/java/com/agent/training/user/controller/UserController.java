package com.agent.training.user.controller;

import com.agent.training.user.entity.User;
import com.agent.training.common.exception.BusinessException;
import com.agent.training.user.dto.UserDTO;
import com.agent.training.user.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.beans.BeanUtils;

import java.util.UUID;

@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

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
        return toDTO(user);
    }

    /**
     * 确保学生已绑定专属 Dify App（用于自由实验模式）。
     * 若不存在则自动创建并写回 users.dify_app_id。
     */
    @PostMapping("/{id}/ensure-dify-app")
    public UserDTO ensureDifyApp(@PathVariable("id") UUID id) {
        User user = userService.ensureDifyApp(id);
        return toDTO(user);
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
