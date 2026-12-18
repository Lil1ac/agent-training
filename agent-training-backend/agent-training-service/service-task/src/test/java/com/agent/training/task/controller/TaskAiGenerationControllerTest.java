package com.agent.training.task.controller;

import com.agent.training.common.exception.GlobalExceptionHandler;
import com.agent.training.common.interceptor.AdminAuthInterceptor;
import com.agent.training.common.interceptor.RequestAuthenticationInterceptor;
import com.agent.training.common.utils.JwtUtils;
import com.agent.training.task.service.PracticeAiService;
import com.agent.training.task.service.TaskAiGenerationService;
import com.agent.training.task.service.TaskConfigImportService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TaskAiGenerationControllerTest {
    private static final String PATH = "/api/task/manage/config/generate";
    private final JwtUtils jwt = new JwtUtils(UUID.randomUUID().toString(), 60_000, 120_000);
    private final TaskAiGenerationService service = mock(TaskAiGenerationService.class);
    private final PracticeAiService practice = mock(PracticeAiService.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new TaskAiGenerationController(service, practice))
            .addInterceptors(new RequestAuthenticationInterceptor(jwt), new AdminAuthInterceptor())
            .setControllerAdvice(new GlobalExceptionHandler()).build();

    @Test
    void studentAndNonStringRequirementAreRejectedBeforeGeneration() throws Exception {
        mvc.perform(post(PATH).header("Authorization", token(UUID.randomUUID(), "student"))
                        .contentType("application/json").content("{\"requirement\":\"会议纪要\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post(PATH).header("Authorization", token(UUID.randomUUID(), "teacher"))
                        .contentType("application/json").content("{\"requirement\":123}"))
                .andExpect(jsonPath("$.code").value(400));
        mvc.perform(post(PATH).header("Authorization", token(UUID.randomUUID(), "teacher"))
                        .contentType("application/json").content("{\"requirement\":\"会议纪要\",\"modelId\":\"invalid\"}"))
                .andExpect(jsonPath("$.code").value(400));
        mvc.perform(post(PATH).header("Authorization", token(UUID.randomUUID(), "teacher"))
                        .contentType("application/json").content("{\"requirement\":\"teacher-private-text"))
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("请提交有效的实训要求。"));
        verifyNoInteractions(service);
    }

    @Test
    void teacherGetsPreviewAndActorComesFromVerifiedIdentity() throws Exception {
        UUID teacher = UUID.randomUUID();
        var draft = new ObjectMapper().createObjectNode().put("name", "会议纪要");
        UUID modelId = UUID.randomUUID();
        when(service.generate(teacher, modelId, "整理会议纪要")).thenReturn(new TaskConfigImportService.Preview(draft, List.of()));
        mvc.perform(post(PATH).header("Authorization", token(teacher, "teacher"))
                        .contentType("application/json")
                        .content("{\"requirement\":\"整理会议纪要\",\"modelId\":\"" + modelId + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.draft.name").value("会议纪要"))
                .andExpect(jsonPath("$.warnings").isArray());
    }

    private String token(UUID userId, String role) {
        return "Bearer " + jwt.generateAccessToken(userId, "test", role);
    }

    @Test
    void practiceUsesVerifiedTeacherAndRejectsAdditionalFieldsBeforeCallingModel() throws Exception {
        String path = "/api/task/manage/practice/generate";
        UUID teacher = UUID.randomUUID();
        UUID id = UUID.randomUUID();
        mvc.perform(post(path).header("Authorization", token(UUID.randomUUID(), "student"))
                        .contentType("application/json").content("{\"requirement\":\"分类\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post(path).header("Authorization", token(teacher, "teacher"))
                        .contentType("application/json").content("{\"requirement\":\"分类\",\"publish\":true}"))
                .andExpect(jsonPath("$.code").value(400));
        verifyNoInteractions(service, practice);
        when(practice.create(teacher, null, "分类")).thenReturn(id);
        mvc.perform(post(path).header("Authorization", token(teacher, "teacher"))
                        .contentType("application/json").content("{\"requirement\":\"分类\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$").value(id.toString()));
    }
}
