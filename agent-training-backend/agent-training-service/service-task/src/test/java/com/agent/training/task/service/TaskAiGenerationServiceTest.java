package com.agent.training.task.service;

import com.agent.training.common.exception.BusinessException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class TaskAiGenerationServiceTest {
    private static final String PLAN = "{\"dsl\":{},\"recipe\":{}}";
    private final ObjectMapper mapper = new ObjectMapper();
    private final TaskAiPlanGenerator model = mock(TaskAiPlanGenerator.class);
    private final TaskAiSkillCompiler compiler = mock(TaskAiSkillCompiler.class);
    private final TaskConfigImportService taskConfigs = mock(TaskConfigImportService.class);
    private final TaskAiGenerationService generation = new TaskAiGenerationService(model, compiler, taskConfigs, mapper,
            resource("system instructions"), resource("example plan"));

    @Test
    void compilesFencedModelJsonAndReturnsOnlyTheExistingPreview() throws Exception {
        var plan = mapper.readTree(PLAN);
        var draft = mapper.createObjectNode().put("name", "会议纪要");
        var preview = new TaskConfigImportService.Preview(draft, List.of("请检查"));
        UUID teacher = UUID.randomUUID();
        when(model.generatePlan(eq(teacher), isNull(), anyString(), eq("整理会议纪要"))).thenReturn("```json\n" + PLAN + "\n```");
        when(compiler.compile(plan)).thenReturn(draft);
        when(taskConfigs.preview(draft)).thenReturn(preview);

        assertThat(generation.generate(teacher, null, "  整理会议纪要  ")).isEqualTo(preview);
        verify(model).generatePlan(eq(teacher), isNull(), org.mockito.ArgumentMatchers.contains("system instructions"), eq("整理会议纪要"));
        verify(model).generatePlan(eq(teacher), isNull(), org.mockito.ArgumentMatchers.contains("example plan"), eq("整理会议纪要"));
        verify(taskConfigs).preview(draft);
        verifyNoMoreInteractions(taskConfigs);
    }

    @Test
    void distinguishesUnsupportedRequestsAndRejectsExtraModelContent() {
        UUID teacher = UUID.randomUUID();
        when(model.generatePlan(any(), isNull(), anyString(), anyString()))
                .thenReturn("{\"unsupported\":true}", PLAN + "\n{}", "{\"dsl\":{},\"recipe\":{},\"dsl\":{}}");
        assertThatThrownBy(() -> generation.generate(teacher, null, "需要分支"))
                .isInstanceOfSatisfying(BusinessException.class, error -> assertThat(error.getErrorCode()).isEqualTo("task_ai_unsupported"));
        assertThatThrownBy(() -> generation.generate(teacher, null, "整理文档")).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> generation.generate(teacher, null, "整理文档")).isInstanceOf(BusinessException.class);
        verifyNoInteractions(compiler, taskConfigs);
    }

    @Test
    void doesNotExposeGeneratedContentInCompilationOrValidationErrors() {
        var draft = mapper.createObjectNode();
        when(model.generatePlan(any(), isNull(), anyString(), anyString())).thenReturn(PLAN);
        when(compiler.compile(any())).thenReturn(draft);
        when(taskConfigs.preview(draft)).thenThrow(new BusinessException("bad_task_config", "upstream-private-value"));

        assertThatThrownBy(() -> generation.generate(UUID.randomUUID(), null, "teacher-private-text"))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.getCode()).isEqualTo(502);
                    assertThat(error.getMessage()).doesNotContain("upstream-private-value", "teacher-private-text");
                });
    }

    @Test
    void enforcesPerTeacherAndInstanceConcurrencyAndReleasesSlots() throws Exception {
        var entered = new CountDownLatch(2);
        var release = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        List<UUID> teachers = IntStream.range(0, 2).mapToObj(i -> UUID.randomUUID()).toList();
        var draft = mapper.createObjectNode();
        when(model.generatePlan(any(), isNull(), anyString(), anyString())).thenAnswer(invocation -> {
            entered.countDown();
            if (!release.await(8, TimeUnit.SECONDS)) throw new IllegalStateException("test generation did not release");
            return PLAN;
        });
        when(compiler.compile(any())).thenReturn(draft);
        when(taskConfigs.preview(draft)).thenReturn(new TaskConfigImportService.Preview(draft, List.of()));

        try {
            var running = teachers.stream().map(teacher -> executor.submit(() -> generation.generate(teacher, null, "会议"))).toList();
            assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
            assertThatThrownBy(() -> generation.generate(teachers.get(0), null, "重复生成"))
                    .isInstanceOfSatisfying(BusinessException.class, error -> assertThat(error.getCode()).isEqualTo(429));
            assertThatThrownBy(() -> generation.generate(UUID.randomUUID(), null, "超出容量"))
                    .isInstanceOfSatisfying(BusinessException.class, error -> assertThat(error.getCode()).isEqualTo(429));
            release.countDown();
            for (var run : running) assertThat(run.get(5, TimeUnit.SECONDS).draft()).isEqualTo(draft);
            assertThat(generation.generate(teachers.get(0), null, "再次生成").draft()).isEqualTo(draft);
        } finally {
            release.countDown();
            executor.shutdownNow();
        }
    }

    private static ByteArrayResource resource(String text) {
        return new ByteArrayResource(text.getBytes(StandardCharsets.UTF_8));
    }
}
