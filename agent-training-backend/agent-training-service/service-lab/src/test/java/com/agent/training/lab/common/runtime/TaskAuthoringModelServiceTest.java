package com.agent.training.lab.common.runtime;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.task.dto.TaskAuthoringRequest;
import com.dify.infra.console.request.DifyWorkflowRunRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class TaskAuthoringModelServiceTest {
    private final GraphSnapshotRunClient engine = mock(GraphSnapshotRunClient.class);
    private final ObjectMapper json = new ObjectMapper();
    private final TaskAuthoringModelService service = new TaskAuthoringModelService(engine, json);
    private final TaskAuthoringRequest request = new TaskAuthoringRequest(UUID.randomUUID(), "unit/provider", "unit-chat",
            "测试用系统提示正文", "教师需求");

    @Test void returnsOnlyTheSuccessfulTerminalOutputFromTheFixedModelGraph() {
        when(engine.stream(anyMap(), eq("workflow"), any(), any(), any(), any())).thenAnswer(call -> {
            var graph = json.valueToTree(call.getArgument(0));
            assertThat(graph.at("/graph/nodes/1/data/model/provider").asText()).isEqualTo("unit/provider");
            assertThat(graph.at("/graph/nodes/1/data/model/name").asText()).isEqualTo("unit-chat");
            assertThat(graph.toString()).doesNotContain(request.requirement(), request.instructions());
            DifyWorkflowRunRequest input = call.getArgument(2);
            assertThat(json.valueToTree(input.getInputs()).path("requirement").asText()).isEqualTo("教师需求");
            assertThat(json.valueToTree(input.getInputs()).path("instructions").asText()).isEqualTo(request.instructions());
            assertThat((UUID) call.getArgument(3)).isNotEqualTo(request.teacherId());
            return Flux.just(event("{\"event\":\"text_chunk\",\"data\":{\"text\":\"partial\"}}"),
                    event("{\"event\":\"workflow_finished\",\"data\":{\"status\":\"succeeded\",\"outputs\":{\"plan\":\"{}\"}}}"));
        });

        assertThat(service.generate(request)).isEqualTo("{}");
    }

    @Test void failsWithoutASuccessfulTerminalEventAndReportsEngineCapacity() {
        when(engine.stream(anyMap(), anyString(), any(), any(), any(), any())).thenReturn(
                Flux.just(event("{\"event\":\"text_chunk\",\"data\":{\"text\":\"{}\"}}")),
                Flux.just(event("{\"event\":\"error\",\"code\":\"runtime_busy\"}")));

        assertThatThrownBy(() -> service.generate(request)).isInstanceOfSatisfying(BusinessException.class,
                error -> assertThat(error.getCode()).isEqualTo(502));
        assertThatThrownBy(() -> service.generate(request)).isInstanceOfSatisfying(BusinessException.class,
                error -> assertThat(error.getCode()).isEqualTo(429));
    }

    private static ServerSentEvent<String> event(String data) {
        return ServerSentEvent.builder(data).build();
    }
}
