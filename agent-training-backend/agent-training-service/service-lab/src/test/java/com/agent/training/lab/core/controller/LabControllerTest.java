package com.agent.training.lab.core.controller;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.exception.PoolErrorCodes;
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
        LabController controller = new LabController(labService);
        UUID userId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();
        LabRunRequest request = new LabRunRequest();
        request.setUserId(userId);
        request.setTaskId(taskId);
        when(labService.runStream(userId, taskId, request, "experiment"))
                .thenReturn(Flux.error(new BusinessException(
                        PoolErrorCodes.APP_POOL_QUEUED,
                        "执行环境繁忙，已进入队列"
                )));

        Flux<ServerSentEvent<String>> body = controller.executeStream("experiment", request).getBody();

        StepVerifier.create(body)
                .assertNext(event -> {
                    assertThat(event.event()).isEqualTo("error");
                    assertThat(event.data()).contains(PoolErrorCodes.APP_POOL_QUEUED);
                    assertThat(event.data()).contains("执行环境繁忙");
                })
                .verifyComplete();
    }
}
