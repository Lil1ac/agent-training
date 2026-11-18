package com.agent.training.user.controller;

import com.agent.training.common.exception.GlobalExceptionHandler;
import com.agent.training.common.interceptor.AdminAuthInterceptor;
import com.agent.training.common.interceptor.RequestAuthenticationInterceptor;
import com.agent.training.common.utils.JwtUtils;
import com.agent.training.user.converter.UserConverter;
import com.agent.training.user.dto.UserRegistrationRequest;
import com.agent.training.user.dto.UserRegistrationRequestToUserMapperImpl;
import com.agent.training.user.entity.User;
import com.agent.training.user.service.UserService;
import io.github.linpeilie.Converter;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class UserAuthorizationTest {
    private final JwtUtils jwt = new JwtUtils(UUID.randomUUID().toString(), 60_000, 120_000);
    private final UserService users = mock(UserService.class);

    private MockMvc mvc() {
        Converter converter = mock(Converter.class);
        when(converter.convert(any(UserRegistrationRequest.class), eq(User.class)))
                .thenAnswer(call -> new UserRegistrationRequestToUserMapperImpl()
                        .convert(call.getArgument(0, UserRegistrationRequest.class)));
        return MockMvcBuilders.standaloneSetup(new UserController(users, jwt, new UserConverter(), converter))
                .addInterceptors(new RequestAuthenticationInterceptor(jwt), new AdminAuthInterceptor())
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    @Test
    void anonymousRegistrationCannotSupplyRoleIdOrFederatedIdentity() throws Exception {
        mvc().perform(post("/api/users/register").contentType("application/json").content("""
                {"username":"new-student","password":"test-password","role":"ADMIN",
                 "id":"11111111-1111-1111-1111-111111111111","externalId":"administrator"}
                """))
                .andExpect(status().isOk()).andExpect(jsonPath("$.role").value("student"))
                .andExpect(jsonPath("$.password").doesNotExist());
        var saved = ArgumentCaptor.forClass(User.class);
        verify(users).register(saved.capture());
        assertThat(saved.getValue().getId()).isNull();
        assertThat(saved.getValue().getExternalId()).isNull();
    }

    @Test
    void studentAndTeacherCannotGrantRolesThroughLegacyUpdateEndpoint() throws Exception {
        for (String role : new String[]{"student", "teacher"}) {
            mvc().perform(patch("/api/users/" + UUID.randomUUID())
                            .header("Authorization", "Bearer " + jwt.generateAccessToken(UUID.randomUUID(), "test", role))
                            .contentType("application/json").content("{\"role\":\"ADMIN\"}"))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(users);
    }
}
