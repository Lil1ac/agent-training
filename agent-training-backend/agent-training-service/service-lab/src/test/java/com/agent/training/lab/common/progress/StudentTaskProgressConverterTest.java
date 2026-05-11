package com.agent.training.lab.common.progress;

import com.agent.training.lab.common.progress.entity.StudentTaskProgress;
import com.agent.training.lab.core.dto.LabStateDTO;
import com.agent.training.lab.core.dto.StudentStandardStateDTO;
import com.agent.training.workflow.dto.StudentWorkflowDTO;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class StudentTaskProgressConverterTest {

    private final StudentTaskProgressConverter converter = new StudentTaskProgressConverter(new ObjectMapper());

    @Test
    void convertsProgressToLabState() {
        StudentTaskProgress progress = progress();

        LabStateDTO dto = converter.toLabStateDTO(progress);

        assertThat(dto.getId()).isEqualTo(progress.getId());
        assertThat(dto.getName()).isEqualTo("实验进度");
        assertThat(dto.getMode()).isEqualTo("standard");
        assertThat(dto.getGraphData()).isEqualTo(Map.of("nodes", List.of(Map.of("id", "start"))));
        assertThat(dto.getCompletedSteps()).containsExactly("step-1", "2");
    }

    @Test
    void convertsProgressToStudentWorkflow() {
        StudentTaskProgress progress = progress();

        StudentWorkflowDTO dto = converter.toStudentWorkflowDTO(progress);

        assertThat(dto.getId()).isEqualTo(progress.getId());
        assertThat(dto.getLastRunId()).isEqualTo("run-1");
        assertThat(dto.getGraphData()).isEqualTo(Map.of("nodes", List.of(Map.of("id", "start"))));
        assertThat(dto.getCompletedSteps()).containsExactly("step-1", 2);
    }

    @Test
    void convertsProgressToStandardStateWithStringCompletedSteps() {
        StudentTaskProgress progress = progress();

        StudentStandardStateDTO dto = converter.toStandardStateDTO(progress);

        assertThat(dto.getCurrentStepIndex()).isEqualTo(1);
        assertThat(dto.getProtocolVersion()).isEqualTo("v2");
        assertThat(dto.getCompletedSteps()).containsExactly("step-1", "2");
        assertThat(dto.getGraphData()).isEqualTo(Map.of("nodes", List.of(Map.of("id", "start"))));
    }

    private static StudentTaskProgress progress() {
        UUID id = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.parse("2026-05-11T12:00:00+08:00");

        StudentTaskProgress progress = new StudentTaskProgress();
        progress.setId(id);
        progress.setUserId(userId);
        progress.setTaskId(taskId);
        progress.setName("实验进度");
        progress.setMode("standard");
        progress.setStatus("IN_PROGRESS");
        progress.setCurrentStepIndex(1);
        progress.setProtocolVersion("v2");
        progress.setLastRunId("run-1");
        progress.setCreatedAt(now);
        progress.setUpdatedAt(now.plusMinutes(1));
        progress.setGraphData("{\"nodes\":[{\"id\":\"start\"}]}");
        progress.setCompletedSteps("[\"step-1\",2]");
        return progress;
    }
}
