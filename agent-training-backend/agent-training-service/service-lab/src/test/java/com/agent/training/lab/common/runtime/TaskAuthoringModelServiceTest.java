package com.agent.training.lab.common.runtime;

import com.agent.training.workflow.client.NodeRuntimeClient.OutputContract;
import com.agent.training.workflow.client.NodeRuntimeClient.Workload;
import com.agent.training.common.exception.BusinessException;
import com.agent.training.task.dto.TaskAuthoringRequest;
import com.agent.training.lab.common.runtime.dag.WorkflowDag;
import com.agent.training.model.client.PlatformModelClient;
import com.agent.training.model.dto.PlatformModelBinding;
import org.junit.jupiter.api.Test;

import java.util.List;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class TaskAuthoringModelServiceTest {
    private final NodeCapabilities nodes = mock(NodeCapabilities.class);
    private final PlatformModelClient models = mock(PlatformModelClient.class);
    private final TaskAuthoringModelService service = new TaskAuthoringModelService(nodes, models);
    private final PlatformModelBinding binding = new PlatformModelBinding(UUID.randomUUID(), "llm", "unit/provider", "unit-chat", 1L);
    private final TaskAuthoringRequest request = new TaskAuthoringRequest(UUID.randomUUID(), "unit/provider", "unit-chat",
            "测试用系统提示正文", "教师需求");

    @Test void sendsTeacherInputAsDataToTheSelectedModel() {
        when(models.resolveChat(request.provider(), request.model())).thenReturn(binding);
        when(nodes.complete(eq(request.teacherId()), eq(binding), eq(List.of(
                new NodeCapabilities.Message("system", request.instructions()),
                new NodeCapabilities.Message("user", request.requirement()))), any(), eq(Workload.INTERACTIVE), eq(OutputContract.OBJECT)))
                .thenReturn(new NodeCapabilities.Completion("{}", 1L, 1L));
        assertThat(service.generate(request)).isEqualTo("{}");
    }

    @Test void distinguishesCapacityFromFailedInference() {
        when(models.resolveChat(request.provider(), request.model())).thenReturn(binding);
        when(nodes.complete(any(), any(), any(), any(), eq(Workload.INTERACTIVE), eq(OutputContract.OBJECT)))
                .thenThrow(new WorkflowDag.NodeFailure(WorkflowDag.Status.FAILED))
                .thenThrow(new WorkflowDag.NodeFailure(WorkflowDag.Status.BUSY));
        assertThatThrownBy(() -> service.generate(request)).isInstanceOfSatisfying(BusinessException.class,
                error -> assertThat(error.getCode()).isEqualTo(502));
        assertThatThrownBy(() -> service.generate(request)).isInstanceOfSatisfying(BusinessException.class,
                error -> assertThat(error.getCode()).isEqualTo(429));
    }

    @Test void missingModelNeverRuns() {
        assertThatThrownBy(() -> service.generate(request)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(nodes);
    }
}
