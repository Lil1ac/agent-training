package com.agent.training.task.controller;

import com.agent.training.common.exception.GlobalExceptionHandler;
import com.agent.training.common.interceptor.AdminAuthInterceptor;
import com.agent.training.common.interceptor.RequestAuthenticationInterceptor;
import com.agent.training.common.utils.JwtUtils;
import com.agent.training.task.service.PracticeJobs;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class PracticeJobControllerTest {
    private static final String PATH = "/api/task/manage/practice/jobs";
    private final JwtUtils jwt = new JwtUtils(UUID.randomUUID().toString(), 60_000, 120_000);
    private final PracticeJobs jobs = mock(PracticeJobs.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new PracticeJobController(jobs))
            .addInterceptors(new RequestAuthenticationInterceptor(jwt), new AdminAuthInterceptor())
            .setControllerAdvice(new GlobalExceptionHandler()).build();

    @Test
    void teacherReportsUseVerifiedOwnerAndCannotBeCached() throws Exception {
        var teacher = UUID.randomUUID();
        var task = UUID.randomUUID();
        var id = UUID.randomUUID();
        String token = "Bearer " + jwt.generateAccessToken(teacher, "teacher", "teacher");
        when(jobs.detail(teacher, id)).thenReturn(new PracticeJobs.Report(null, List.of(), List.of(), "复核"));
        mvc.perform(get(PATH).param("taskId", task.toString()).header("Authorization", token))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"));
        mvc.perform(get(PATH + "/" + id).header("Authorization", token))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.analysis").value("复核"));
        verify(jobs).list(teacher, task);
        verify(jobs).detail(teacher, id);
    }

    @Test
    void studentCannotReadJobsOrPrivateTrialResults() throws Exception {
        String token = "Bearer " + jwt.generateAccessToken(UUID.randomUUID(), "student", "student");
        for (String path : List.of(PATH, PATH + "/" + UUID.randomUUID())) {
            mvc.perform(get(path).header("Authorization", token)).andExpect(status().isForbidden());
        }
        verifyNoInteractions(jobs);
    }
}
