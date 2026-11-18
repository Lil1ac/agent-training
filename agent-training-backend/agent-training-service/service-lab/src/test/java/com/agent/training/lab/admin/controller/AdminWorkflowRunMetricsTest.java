package com.agent.training.lab.admin.controller;

import com.agent.training.common.exception.GlobalExceptionHandler;
import com.agent.training.common.interceptor.AdminAuthInterceptor;
import com.agent.training.common.interceptor.RequestAuthenticationInterceptor;
import com.agent.training.common.utils.JwtUtils;
import com.agent.training.lab.common.runtime.WorkflowRunEndpoint;
import com.agent.training.lab.common.runtime.WorkflowRunMetrics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminWorkflowRunMetricsTest {
    private static final String PATH = "/api/lab/admin/runtime-metrics";
    private final JwtUtils jwt = new JwtUtils("metrics-test-signing-key-with-at-least-32-bytes", 60_000, 60_000);
    private final WorkflowRunMetrics metrics = mock(WorkflowRunMetrics.class);
    private final WorkflowRunEndpoint actuator = new WorkflowRunEndpoint(metrics, jwt);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new AdminWorkflowRunMetricsController(metrics))
                .addInterceptors(new RequestAuthenticationInterceptor(jwt), new AdminAuthInterceptor())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void adminCanReadBothEntries() throws Exception {
        var snapshot = new WorkflowRunMetrics.Snapshot("shared_database", 1, 0, 4, 2, 1300L, 190L);
        when(metrics.snapshot()).thenReturn(snapshot);
        String admin = accessToken("admin");
        mvc.perform(get(PATH).header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.queued").value(1))
                .andExpect(jsonPath("$.data.running").value(4))
                .andExpect(jsonPath("$.data.auditPending").value(2))
                .andExpect(jsonPath("$.data.oldestWaitMs").value(1300));
        assertEquals(snapshot, actuator.snapshot(admin).getBody().getData());
        assertEquals(401, actuator.snapshot(null).getStatusCode().value());
    }

    @ParameterizedTest
    @ValueSource(strings = {"student", "teacher"})
    void nonAdminsCannotReadEitherEntry(String role) throws Exception {
        String token = accessToken(role);
        mvc.perform(get(PATH).header("Authorization", token)).andExpect(status().isForbidden());
        mvc.perform(get(PATH).header("Authorization", token).header("X-User-Role", "admin"))
                .andExpect(status().isForbidden());
        assertEquals(403, actuator.snapshot(token).getStatusCode().value());
        verifyNoInteractions(metrics);
    }

    @Test
    void anonymousAndRefreshTokenCannotReadEitherEntry() throws Exception {
        mvc.perform(get(PATH)).andExpect(status().isUnauthorized());
        String refresh = "Bearer " + jwt.generateRefreshToken(UUID.randomUUID());
        mvc.perform(get(PATH).header("Authorization", refresh)).andExpect(status().isUnauthorized());
        assertEquals(401, actuator.snapshot(refresh).getStatusCode().value());
        verifyNoInteractions(metrics);
    }

    private String accessToken(String role) {
        return "Bearer " + jwt.generateAccessToken(UUID.randomUUID(), "metrics-test", role);
    }
}
