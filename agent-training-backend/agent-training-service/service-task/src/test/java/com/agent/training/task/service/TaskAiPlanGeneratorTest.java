package com.agent.training.task.service;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.model.client.PlatformModelClient;
import com.agent.training.model.dto.PlatformModelBinding;
import com.agent.training.task.client.TaskAuthoringClient;
import com.agent.training.task.dto.TaskAuthoringRequest;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class TaskAiPlanGeneratorTest {
    private final PlatformModelClient catalog = mock(PlatformModelClient.class);
    private final TaskAuthoringClient runtime = mock(TaskAuthoringClient.class);
    private final TaskAiModelClient external = mock(TaskAiModelClient.class);
    private final TaskAiPlanGenerator generator = new TaskAiPlanGenerator(catalog, runtime, external);
    private final UUID teacher = UUID.randomUUID();
    private final PlatformModelBinding model = new PlatformModelBinding(UUID.randomUUID(), "llm", "unit/provider", "unit-chat");
    private final TaskAuthoringRequest request = new TaskAuthoringRequest(teacher, model.provider(), model.model(), "编写规则", "教师需求");

    @Test void prefersThePlatformBindingAndPassesTheVerifiedTeacher() {
        when(catalog.defaultLlm()).thenReturn(model);
        when(runtime.generate(request)).thenReturn(new TaskAuthoringRequest.Result("{}"));

        assertThat(generator.generatePlan(teacher, null, "编写规则", "教师需求")).isEqualTo("{}");
        verifyNoInteractions(external);
    }

    @Test void resolvesAnExplicitChoiceThroughTheAvailableCatalog() {
        when(catalog.resolveLlm(model.id())).thenReturn(model);
        when(runtime.generate(request)).thenReturn(new TaskAuthoringRequest.Result("{}"));

        assertThat(generator.generatePlan(teacher, model.id(), "编写规则", "教师需求")).isEqualTo("{}");
        verify(catalog, never()).defaultLlm();
        assertThatThrownBy(() -> generator.generatePlan(teacher, UUID.randomUUID(), "编写规则", "教师需求"))
                .isInstanceOfSatisfying(BusinessException.class, error -> assertThat(error.getCode()).isEqualTo(400));
        verifyNoInteractions(external);
    }

    @Test void usesTheOptionalExternalModelWhenNoPlatformModelIsSelected() {
        when(external.configured()).thenReturn(true);
        when(external.generatePlan("编写规则", "教师需求")).thenReturn("{}");

        assertThat(generator.generatePlan(teacher, null, "编写规则", "教师需求")).isEqualTo("{}");
        verifyNoInteractions(runtime);
    }

    @Test void doesNotSendTeacherInputElsewhereAfterPlatformInferenceFails() {
        when(catalog.defaultLlm()).thenReturn(model);
        when(runtime.generate(request)).thenThrow(new BusinessException(504, "private upstream payload"));

        assertThatThrownBy(() -> generator.generatePlan(teacher, null, "编写规则", "教师需求"))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.getCode()).isEqualTo(504);
                    assertThat(error.getMessage()).doesNotContain("private upstream payload");
                });
        verifyNoInteractions(external);
    }
}
