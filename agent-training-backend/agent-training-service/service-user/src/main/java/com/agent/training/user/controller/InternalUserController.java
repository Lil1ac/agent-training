package com.agent.training.user.controller;

import com.agent.training.user.converter.UserConverter;
import com.agent.training.user.dto.UserDTO;
import com.agent.training.user.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/internal/users")
@RequiredArgsConstructor
public class InternalUserController {
    private final UserService users;
    private final UserConverter converter;

    @GetMapping("/{id}")
    public UserDTO getUser(@PathVariable UUID id) {
        return converter.toDTO(users.getById(id));
    }
}
