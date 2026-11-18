package com.agent.training.lab.core.controller;

import com.agent.training.common.exception.GlobalExceptionHandler;
import com.agent.training.common.interceptor.AdminAuthInterceptor;
import com.agent.training.common.interceptor.RequestAuthenticationInterceptor;
import com.agent.training.common.utils.JwtUtils;
import com.agent.training.lab.common.progress.service.StudentTaskProgressService;
import com.agent.training.lab.common.runtime.WorkflowRunStore;
import com.agent.training.lab.core.evaluation.MeetingNotesEvaluation;
import com.agent.training.lab.core.evaluation.MeetingNotesEvaluationRunner;
import com.agent.training.lab.core.evaluation.MeetingNotesEvaluationService;
import com.agent.training.lab.core.evaluation.MeetingNotesEvaluationStore;
import com.agent.training.lab.core.validation.LabTaskAuthorization;
import com.agent.training.task.client.TaskClient;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class MeetingNotesEvaluationAuthorizationTest {
    @Test
    void staleTeacherFormReceivesANonCacheableHttpConflict() throws Exception {
        var jwt = new JwtUtils(UUID.randomUUID().toString(), 60_000, 120_000);
        UUID run = UUID.randomUUID();
        var runs = mock(WorkflowRunStore.class);
        when(runs.findSubmission(run)).thenReturn(mock(WorkflowRunStore.SubmissionEvidence.class));
        var evaluations = new MeetingNotesEvaluationService(mock(MeetingNotesEvaluationStore.class), runs,
                mock(StudentTaskProgressService.class), mock(TaskClient.class), mock(MeetingNotesEvaluationRunner.class));
        var mvc = MockMvcBuilders.standaloneSetup(new MeetingNotesEvaluationController(evaluations, mock(LabTaskAuthorization.class)))
                .addInterceptors(new RequestAuthenticationInterceptor(jwt), new AdminAuthInterceptor())
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        String token = "Bearer " + jwt.generateAccessToken(UUID.randomUUID(), "teacher", "teacher");
        mvc.perform(post("/api/lab/submissions/" + run + "/evaluation/review").header("Authorization", token)
                        .contentType("application/json").content("""
                                {"passed":true,"reason":"旧页面的意见"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.code").value(409))
                .andExpect(jsonPath("$.error.code").value("evaluation_review_conflict"));
    }

    @Test
    void studentUsesVerifiedIdentityAndCannotReadReviewOrRetryHiddenCases() throws Exception {
        var jwt = new JwtUtils(UUID.randomUUID().toString(), 60_000, 120_000);
        var service = mock(MeetingNotesEvaluationService.class);
        var authorization = mock(LabTaskAuthorization.class);
        var mvc = MockMvcBuilders.standaloneSetup(new MeetingNotesEvaluationController(service, authorization))
                .addInterceptors(new RequestAuthenticationInterceptor(jwt), new AdminAuthInterceptor())
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        UUID user = UUID.randomUUID();
        UUID task = UUID.randomUUID();
        UUID run = UUID.randomUUID();
        String token = "Bearer " + jwt.generateAccessToken(user, "test", "student");
        String teacherEndpoint = "/api/lab/submissions/" + run + "/evaluation";
        var result = new MeetingNotesEvaluation.Summary(MeetingNotesEvaluation.Status.PASSED, run, List.of(), 2, 2);
        when(service.student(user, task)).thenReturn(result);

        mvc.perform(get(teacherEndpoint).header("Authorization", token).header("X-User-Role", "teacher"))
                .andExpect(status().isForbidden());
        mvc.perform(post(teacherEndpoint + "/review").header("Authorization", token))
                .andExpect(status().isForbidden());
        mvc.perform(post(teacherEndpoint + "/cases/1/retry").header("Authorization", token))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/lab/meeting-notes-evaluation/preview").header("Authorization", token))
                .andExpect(status().isForbidden());
        verifyNoInteractions(service);

        String studentEndpoint = "/api/lab/standard/evaluation";
        mvc.perform(get(studentEndpoint).header("Authorization", token)
                        .header("X-User-Id", UUID.randomUUID().toString()).param("taskId", task.toString()))
                .andExpect(status().isForbidden());
        mvc.perform(get(studentEndpoint).header("Authorization", token)
                        .header("X-User-Id", user.toString()).param("taskId", task.toString()))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.status").value("PASSED"))
                .andExpect(jsonPath("$.data.cases").doesNotExist());
        verify(service).student(user, task);
        verify(authorization).authorize(task);
    }

    @Test
    void teacherCanQueueCaseRetryWithVerifiedIdentity() throws Exception {
        var jwt = new JwtUtils(UUID.randomUUID().toString(), 60_000, 120_000);
        var service = mock(MeetingNotesEvaluationService.class);
        var mvc = MockMvcBuilders.standaloneSetup(new MeetingNotesEvaluationController(service, mock(LabTaskAuthorization.class)))
                .addInterceptors(new RequestAuthenticationInterceptor(jwt), new AdminAuthInterceptor())
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        UUID teacher = UUID.randomUUID();
        UUID run = UUID.randomUUID();
        String token = "Bearer " + jwt.generateAccessToken(teacher, "test", "teacher");
        String endpoint = "/api/lab/submissions/" + run + "/evaluation/cases/1/retry";
        var queued = new MeetingNotesEvaluation.Detail(MeetingNotesEvaluation.Status.PENDING, run, List.of(), null, null,
                List.of(), null, null, null, MeetingNotesEvaluation.Kind.KNOWLEDGE_QA, null);
        when(service.retryKnowledgeQaCase(run, 1)).thenReturn(queued);

        mvc.perform(post(endpoint).header("Authorization", token).header("X-User-Id", UUID.randomUUID().toString()))
                .andExpect(status().isForbidden());
        verifyNoInteractions(service);
        mvc.perform(post(endpoint).header("Authorization", token).header("X-User-Id", teacher.toString()))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andExpect(jsonPath("$.data.kind").value("KNOWLEDGE_QA"));
        verify(service).retryKnowledgeQaCase(run, 1);
    }
}
