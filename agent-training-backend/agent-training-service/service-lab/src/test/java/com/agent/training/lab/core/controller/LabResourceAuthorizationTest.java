package com.agent.training.lab.core.controller;

import com.agent.training.common.exception.GlobalExceptionHandler;
import com.agent.training.common.interceptor.AdminAuthInterceptor;
import com.agent.training.common.interceptor.RequestAuthenticationInterceptor;
import com.agent.training.common.utils.JwtUtils;
import com.agent.training.lab.core.LabService;
import com.agent.training.lab.core.dto.LabStateDTO;
import com.agent.training.lab.core.validation.LabTaskAuthorization;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.UUID;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class LabResourceAuthorizationTest {
    private final UUID student = UUID.randomUUID();
    private final UUID other = UUID.randomUUID();
    private final JwtUtils jwt = new JwtUtils(UUID.randomUUID().toString(), 60_000, 120_000);
    private final LabService lab = mock(LabService.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new LabController(lab, mock(LabTaskAuthorization.class)))
                .addInterceptors(new RequestAuthenticationInterceptor(jwt), new AdminAuthInterceptor())
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    @Test
    void forgedUserInSaveResetAndStepRequestsIsRejectedBeforeMutation() throws Exception {
        String taskId = UUID.randomUUID().toString();
        String body = "{\"userId\":\"" + other + "\",\"taskId\":\"" + taskId + "\",\"graphData\":{}}";
        for (String path : new String[]{"workflow", "step/validate", "step/complete"}) {
            mvc.perform(post("/api/lab/standard/" + path).header("Authorization", token("student"))
                            .contentType("application/json").content(body))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(post("/api/lab/standard/reset").header("Authorization", token("student"))
                        .param("userId", other.toString()).param("taskId", taskId))
                .andExpect(status().isForbidden());
        verifyNoInteractions(lab);
    }

    @Test
    void studentCannotReadOrDeleteAnotherStudentsWorkflowById() throws Exception {
        UUID id = UUID.randomUUID();
        LabStateDTO workflow = new LabStateDTO();
        workflow.setId(id);
        workflow.setUserId(other);
        workflow.setMode("experiment");
        when(lab.getWorkflowById(id)).thenReturn(workflow);
        mvc.perform(get("/api/lab/experiment/workflow/by-id/" + id).header("Authorization", token("student")))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/lab/experiment/workflow/" + id).header("Authorization", token("student")))
                .andExpect(status().isForbidden());
        verify(lab, never()).deleteWorkflow(id);
        mvc.perform(get("/api/lab/experiment/workflow/by-id/" + id).header("Authorization", token("teacher")))
                .andExpect(status().isOk());
    }

    @Test
    void missingUserFilterCannotListAllStudentsAndRequestedModeIsPreserved() throws Exception {
        mvc.perform(get("/api/lab/experiment/list").header("Authorization", token("student")))
                .andExpect(status().isOk());
        verify(lab).listWorkflows(student, null, "experiment");
    }

    private String token(String role) {
        return "Bearer " + jwt.generateAccessToken(student, "test", role);
    }
}
