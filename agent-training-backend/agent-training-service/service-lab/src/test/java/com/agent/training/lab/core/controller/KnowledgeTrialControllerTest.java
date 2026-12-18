package com.agent.training.lab.core.controller;

import com.agent.training.common.exception.GlobalExceptionHandler;
import com.agent.training.common.interceptor.AdminAuthInterceptor;
import com.agent.training.common.interceptor.RequestAuthenticationInterceptor;
import com.agent.training.common.utils.JwtUtils;
import com.agent.training.lab.core.trial.KnowledgeTrial;
import com.agent.training.lab.core.trial.KnowledgeTrialService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class KnowledgeTrialControllerTest {
    private static final String PATH = "/api/lab/knowledge-qa/trials";
    private final JwtUtils jwt = new JwtUtils(UUID.randomUUID().toString(), 60_000, 120_000);
    private final KnowledgeTrialService service = mock(KnowledgeTrialService.class);
    private final UUID teacher = UUID.randomUUID();
    private final String token = "Bearer " + jwt.generateAccessToken(teacher, "test", "teacher");

    @Test
    void featureFlagAndRoleProtectThePostEvenWithSpoofedHeaders() throws Exception {
        var off = mvc(false);
        off.perform(get(PATH + "/enabled").header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data").value(false));
        off.perform(post(PATH).header("Authorization", token).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isNotFound());
        var on = mvc(true);
        String student = "Bearer " + jwt.generateAccessToken(UUID.randomUUID(), "test", "student");
        on.perform(post(PATH).header("Authorization", student).header("X-User-Role", "teacher")
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        on.perform(post(PATH).header("Authorization", token).header("X-User-Id", UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    void experimentRejectsSpoofingAndCannotUseAuthorEndpoint() throws Exception {
        UUID student = UUID.randomUUID();
        String auth = "Bearer " + jwt.generateAccessToken(student, "test", "student");
        var experiment = new KnowledgeTrial.Experiment(UUID.randomUUID(), UUID.randomUUID());
        String path = "/api/lab/experiment/knowledge-qa/trials/" + experiment.taskId() + "/" + experiment.versionId();
        var input = new KnowledgeTrial.Request(UUID.randomUUID(), null, UUID.randomUUID(), UUID.randomUUID(),
                "我的问题", 1, 2, 50, 2, "回答");
        byte[] request = new ObjectMapper().writeValueAsBytes(input);
        var on = mvc(true);
        on.perform(post(PATH).header("Authorization", auth).contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isForbidden());
        on.perform(post(path).header("Authorization", auth).header("X-User-Id", teacher)
                .contentType(MediaType.APPLICATION_JSON).content(request)).andExpect(status().isForbidden());
        mvc(false).perform(post(path).header("Authorization", auth)
                .contentType(MediaType.APPLICATION_JSON).content(request)).andExpect(status().isNotFound());
        verifyNoInteractions(service);
        on.perform(post(path).header("Authorization", auth).contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"));
        verify(service).run(student, experiment, input);
        on.perform(post(PATH + "/resume").header("Authorization", auth)
                .contentType(MediaType.APPLICATION_JSON).content(request)).andExpect(status().isForbidden());
        on.perform(post(path + "/resume").header("Authorization", auth)
                .contentType(MediaType.APPLICATION_JSON).content(request)).andExpect(status().isOk());
        verify(service).resume(student, experiment, input);
    }

    @Test
    void returnsOnlyPublicTrialFieldsToVerifiedTeacher() throws Exception {
        var input = new KnowledgeTrial.Request(UUID.randomUUID(), null, UUID.randomUUID(), UUID.randomUUID(),
                "测试", 1, 2, 50, 2, "回答");
        when(service.run(teacher, input)).thenReturn(new KnowledgeTrial.Result(input.requestId(),
                null, Map.of(), List.of(), "测试回答"));
        mvc(true).perform(post(PATH).header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                        .content(new ObjectMapper().writeValueAsBytes(input)))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.answer").value("测试回答")).andExpect(jsonPath("$.data.checkpoint").doesNotExist());
        verify(service).run(teacher, input);
        mvc(true).perform(post(PATH + "/resume").header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                .content(new ObjectMapper().writeValueAsBytes(input))).andExpect(status().isOk());
        verify(service).resume(teacher, null, input);
    }

    private MockMvc mvc(boolean enabled) {
        return MockMvcBuilders.standaloneSetup(new KnowledgeTrialController(service, enabled),
                        new ExperimentTrialController(service, enabled, enabled))
                .addInterceptors(new RequestAuthenticationInterceptor(jwt), new AdminAuthInterceptor())
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }
}
