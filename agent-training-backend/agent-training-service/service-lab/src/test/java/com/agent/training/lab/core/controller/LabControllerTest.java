package com.agent.training.lab.core.controller;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.lab.core.LabService;
import com.agent.training.lab.core.dto.LabRunRequest;
import org.junit.jupiter.api.Test;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;
import reactor.test.StepVerifier;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LabControllerTest {

    @Test
    void streamBusinessExceptionIsReturnedAsSseErrorEvent() {
        LabService labService = mock(LabService.class);
        LabController controller = new LabController(labService, mock(com.agent.training.lab.core.validation.LabTaskAuthorization.class));
        UUID userId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();
        LabRunRequest request = new LabRunRequest();
        request.setUserId(UUID.randomUUID());
        request.setTaskId(taskId);
        when(labService.runStream(userId, taskId, request, "experiment"))
                .thenReturn(Flux.error(new BusinessException(
                        "runtime_busy",
                        "图引擎当前并发已满"
                )));

        Flux<ServerSentEvent<String>> body = controller.executeStream("experiment", userId, request).getBody();

        StepVerifier.create(body)
                .assertNext(event -> {
                    assertThat(event.event()).isEqualTo("error");
                    assertThat(event.data()).contains("runtime_busy");
                    assertThat(event.data()).contains("图引擎当前并发已满");
                })
                .verifyComplete();
    }

    @Test
    void synchronousIdempotencyConflictIsReturnedAsSseErrorEvent() {
        LabService labService = mock(LabService.class);
        LabController controller = new LabController(labService, mock(com.agent.training.lab.core.validation.LabTaskAuthorization.class));
        UUID userId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();
        LabRunRequest request = new LabRunRequest();
        request.setTaskId(taskId);
        when(labService.runChatStream(userId, taskId, request, "standard"))
                .thenThrow(new BusinessException("run_request_conflict", "同一请求 ID 的参数不同"));

        StepVerifier.create(controller.executeChatStream("standard", userId, request).getBody())
                .assertNext(event -> assertThat(event.data()).contains("run_request_conflict"))
                .verifyComplete();
    }
}
