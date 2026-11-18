package com.agent.training.lab.core.controller;

import com.agent.training.common.exception.GlobalExceptionHandler;
import com.agent.training.common.interceptor.AdminAuthInterceptor;
import com.agent.training.common.interceptor.RequestAuthenticationInterceptor;
import com.agent.training.common.utils.JwtUtils;
import com.agent.training.lab.common.runtime.WorkflowRunMetrics;
import com.agent.training.task.client.TaskClient;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.UUID;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class TaskRuntimeMetricsControllerTest {
    private final UUID taskId = UUID.randomUUID();
    private final UUID teacherId = UUID.randomUUID();
    private final String path = "/api/lab/tasks/" + taskId + "/runtime-metrics";
    private final JwtUtils jwt = new JwtUtils("task-runtime-metrics-test-signing-key", 60_000, 120_000);
    private final TaskClient tasks = mock(TaskClient.class);
    private final WorkflowRunMetrics metrics = mock(WorkflowRunMetrics.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new TaskRuntimeMetricsController(tasks, metrics))
            .addInterceptors(new RequestAuthenticationInterceptor(jwt), new AdminAuthInterceptor())
            .setControllerAdvice(new GlobalExceptionHandler()).build();

    @Test
    void assignedTeacherGetsUncachedSnapshotForSelectedTask() throws Exception {
        when(tasks.canReadRuntimeMetrics(taskId, teacherId)).thenReturn(true);
        when(metrics.snapshotForTask(taskId)).thenReturn(new WorkflowRunMetrics.TaskSnapshot(2, 8, 1520L));

        mvc.perform(get(path).header("Authorization", token(teacherId, "teacher")))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.waiting").value(2))
                .andExpect(jsonPath("$.data.running").value(8))
                .andExpect(jsonPath("$.data.oldestWaitMs").value(1520));
        verify(metrics).snapshotForTask(taskId);
    }

    @Test
    void otherTeacherCannotClaimTheAssignedTeacherIdentity() throws Exception {
        UUID otherTeacher = UUID.randomUUID();
        mvc.perform(get(path).header("Authorization", token(otherTeacher, "teacher"))
                        .param("teacherId", teacherId.toString()))
                .andExpect(status().isForbidden());
        mvc.perform(get(path).header("Authorization", token(otherTeacher, "teacher"))
                        .header("X-User-Id", teacherId.toString()).header("X-User-Role", "admin"))
                .andExpect(status().isForbidden());
        verify(tasks).canReadRuntimeMetrics(taskId, otherTeacher);
        verifyNoInteractions(metrics);
    }

    @Test
    void studentAndAnonymousAreRejectedBeforeLookingUpTask() throws Exception {
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        mvc.perform(get(path).header("Authorization", token(teacherId, "student")))
                .andExpect(status().isForbidden());
        verifyNoInteractions(tasks, metrics);
    }

    private String token(UUID user, String role) {
        return "Bearer " + jwt.generateAccessToken(user, "task-metrics-test", role);
    }
}
