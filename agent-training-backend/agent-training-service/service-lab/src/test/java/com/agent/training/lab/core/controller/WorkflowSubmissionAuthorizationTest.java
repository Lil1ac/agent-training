package com.agent.training.lab.core.controller;

import com.agent.training.common.exception.GlobalExceptionHandler;
import com.agent.training.common.interceptor.AdminAuthInterceptor;
import com.agent.training.common.interceptor.RequestAuthenticationInterceptor;
import com.agent.training.common.utils.JwtUtils;
import com.agent.training.lab.core.WorkflowSubmissionService;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.UUID;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class WorkflowSubmissionAuthorizationTest {
    @Test
    void onlyVerifiedTeachingRolesCanQuerySubmissionListAndDetail() throws Exception {
        var jwt = new JwtUtils(UUID.randomUUID().toString(), 60_000, 120_000);
        var submissions = mock(WorkflowSubmissionService.class);
        var mvc = MockMvcBuilders.standaloneSetup(new WorkflowSubmissionController(submissions))
                .addInterceptors(new RequestAuthenticationInterceptor(jwt), new AdminAuthInterceptor())
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        UUID userId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();
        UUID runId = UUID.randomUUID();
        String student = "Bearer " + jwt.generateAccessToken(userId, "test", "student");
        String teacher = "Bearer " + jwt.generateAccessToken(UUID.randomUUID(), "test", "teacher");
        String list = "/api/lab/submissions";
        String detail = list + "/" + runId;

        mvc.perform(get(detail)).andExpect(status().isUnauthorized());
        for (String path : new String[]{list, detail}) {
            mvc.perform(get(path).header("Authorization", student)).andExpect(status().isForbidden());
            mvc.perform(get(path).header("Authorization", student).header("X-User-Role", "teacher"))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(submissions);

        mvc.perform(get(list).header("Authorization", teacher)
                        .param("taskId", taskId.toString()).param("userId", userId.toString()))
                .andExpect(status().isOk());
        verify(submissions).list(taskId, userId);
        mvc.perform(get(detail).header("Authorization", teacher)).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"));
        verify(submissions).get(runId);
    }
}
