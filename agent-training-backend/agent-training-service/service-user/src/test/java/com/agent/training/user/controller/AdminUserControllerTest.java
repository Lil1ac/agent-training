package com.agent.training.user.controller;

import com.agent.training.user.converter.UserConverter;
import com.agent.training.user.dto.UserDTO;
import com.agent.training.user.entity.User;
import com.agent.training.user.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.util.DigestUtils;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class AdminUserControllerTest {

    @Test
    void createUserDoesNotReturnPassword() {
        InMemoryUserService userService = new InMemoryUserService();
        AdminUserController controller = new AdminUserController(userService, new UserConverter());

        UserDTO request = new UserDTO();
        request.setUsername("admin-created");
        request.setPassword("secret");
        request.setRole("student");

        UserDTO response = controller.createUser(request);

        assertEquals("admin-created", response.getUsername());
        assertNull(response.getPassword());
        assertEquals(
                DigestUtils.md5DigestAsHex("secret".getBytes(StandardCharsets.UTF_8)),
                userService.saved.getPassword()
        );
    }

    private static class InMemoryUserService extends com.agent.training.user.service.impl.UserServiceImpl {
        private User saved;

        InMemoryUserService() {
            super(new UserConverter());
        }

        @Override
        public User register(User user) {
            if (user.getPassword() != null) {
                user.setPassword(DigestUtils.md5DigestAsHex(user.getPassword().getBytes(StandardCharsets.UTF_8)));
            }
            this.saved = user;
            return user;
        }
    }
}
