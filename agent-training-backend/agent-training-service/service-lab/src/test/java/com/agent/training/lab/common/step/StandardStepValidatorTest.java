package com.agent.training.lab.common.step;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.lab.common.progress.entity.StudentTaskProgress;
import com.agent.training.lab.common.progress.service.StudentTaskProgressService;
import com.agent.training.task.dto.TaskDTO;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class StandardStepValidatorTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private final StudentTaskProgressService progressService = mock(StudentTaskProgressService.class);
    private final StandardStepValidator validator = new StandardStepValidator(progressService, mapper,
            new StandardStepProtocolReader(mapper));

    @Test
    void changedRulesWithSameLabelAndStepCountRequireExplicitReset() {
        TaskDTO task = task("old");
        StudentTaskProgress progress = completed(task);
        assertThat(validator.canRun(progress, task)).isTrue();
        task.setStandardStepProtocol(task("new").getStandardStepProtocol());

        assertThatThrownBy(() -> validator.canRun(progress, task))
                .isInstanceOf(BusinessException.class).hasMessageContaining("重置");
        assertThatThrownBy(() -> validator.validateCurrentStep(progress, task))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> validator.completeCurrentStep(progress, task,
                validator.parseProtocol(task, task.getId()).getSteps().get(0)))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(progressService);
        assertThat(progress.getCompletedSteps()).isEqualTo("[\"step-1\"]");
    }

    @Test
    void objectKeyOrderDoesNotInvalidateProgressButArrayOrderAndRulesDo() throws Exception {
        TaskDTO first = new TaskDTO();
        first.setStandardStepProtocol(mapper.readValue("""
                {"version":"v1","steps":[{"stepId":"a","policy":{"editableFields":{"x":["one","two"]}}}]}
                """, Map.class));
        TaskDTO second = new TaskDTO();
        second.setStandardStepProtocol(mapper.readValue("""
                {"steps":[{"policy":{"editableFields":{"x":["one","two"]}},"stepId":"a"}],"version":"v1"}
                """, Map.class));
        String version = validator.parseProtocol(first, UUID.randomUUID()).getVersion();
        assertThat(version).hasSize(32).isEqualTo(validator.parseProtocol(second, UUID.randomUUID()).getVersion());
        second.setStandardStepProtocol(mapper.readValue("""
                {"version":"v1","steps":[{"stepId":"a","policy":{"editableFields":{"x":["two","one"]}}}]}
                """, Map.class));
        assertThat(validator.parseProtocol(second, UUID.randomUUID()).getVersion()).isNotEqualTo(version);
    }

    @Test
    void indexAloneCannotClaimCompletedStepsAndLegacyLabelsAreNotTrusted() {
        TaskDTO task = task("required");
        StudentTaskProgress progress = completed(task);
        progress.setCompletedSteps("[]");
        progress.setCurrentStepIndex(100);
        assertThat(validator.canRun(progress, task)).isFalse();
        progress.setProtocolVersion("v1");
        assertThatThrownBy(() -> validator.canRun(progress, task)).isInstanceOf(BusinessException.class);
    }

    private TaskDTO task(String expected) {
        TaskDTO task = new TaskDTO();
        task.setId(UUID.randomUUID());
        task.setStandardStepProtocol(Map.of("version", "v1", "steps", List.of(Map.of(
                "stepId", "step-1", "validators", List.of(Map.of("type", "FIELD_EQUALS",
                        "nodeId", "node", "fieldPath", "data.value", "equalsTo", expected))))));
        return task;
    }

    private StudentTaskProgress completed(TaskDTO task) {
        StudentTaskProgress progress = new StudentTaskProgress();
        progress.setTaskId(task.getId());
        progress.setProtocolVersion(validator.parseProtocol(task, task.getId()).getVersion());
        progress.setCurrentStepIndex(1);
        progress.setCompletedSteps("[\"step-1\"]");
        return progress;
    }
}
