package com.agent.training.lab.core.controller;

import com.agent.training.common.exception.GlobalExceptionHandler;
import com.agent.training.common.interceptor.AdminAuthInterceptor;
import com.agent.training.common.interceptor.RequestAuthenticationInterceptor;
import com.agent.training.common.utils.JwtUtils;
import com.agent.training.lab.core.evaluation.GenericEvaluationPreviewService;
import com.agent.training.lab.core.evaluation.MeetingNotesEvaluation.Case;
import com.agent.training.lab.core.evaluation.MeetingNotesEvaluation.Check;
import com.agent.training.lab.core.evaluation.MeetingNotesEvaluation.Status;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class GenericEvaluationPreviewAuthorizationTest {
    @Test
    void previewsOnlyWithVerifiedTeacherIdentityAndDoesNotCacheResult() throws Exception {
        var jwt = new JwtUtils(UUID.randomUUID().toString(), 60_000, 120_000);
        var service = mock(GenericEvaluationPreviewService.class);
        var mvc = MockMvcBuilders.standaloneSetup(new GenericEvaluationPreviewController(service))
                .addInterceptors(new RequestAuthenticationInterceptor(jwt), new AdminAuthInterceptor())
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        UUID task = UUID.randomUUID();
        UUID teacher = UUID.randomUUID();
        String endpoint = "/api/lab/generic-grading/" + task + "/preview";
        String payload = "{\"testCase\":{\"name\":\"隐藏素材\"}}";

        mvc.perform(post(endpoint).header("Authorization", "Bearer " + jwt.generateAccessToken(UUID.randomUUID(), "test", "student"))
                        .header("X-User-Role", "teacher").contentType("application/json").content(payload))
                .andExpect(status().isForbidden());
        verifyNoInteractions(service);

        var failed = new Case("隐藏素材", Status.FAILED, Map.of(), "输出", List.of(
                new Check("contains", Status.FAILED, "未包含要求内容", "办理指引")), null);
        when(service.preview(eq(task), eq(teacher), any())).thenReturn(failed);
        mvc.perform(post(endpoint).header("Authorization", "Bearer " + jwt.generateAccessToken(teacher, "test", "teacher"))
                        .contentType("application/json").content(payload))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.checks[0].label").value("办理指引"));
        verify(service).preview(eq(task), eq(teacher), argThat(request -> "隐藏素材".equals(request.testCase().path("name").asText())));
    }
}
