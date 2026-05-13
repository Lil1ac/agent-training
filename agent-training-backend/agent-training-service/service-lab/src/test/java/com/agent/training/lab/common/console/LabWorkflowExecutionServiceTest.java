package com.agent.training.lab.common.console;

import com.agent.training.execution.client.ExecutionClient;
import com.agent.training.execution.dto.ExecutionTraceDTO;
import com.agent.training.lab.common.progress.service.StudentTaskProgressService;
import com.agent.training.lab.common.timeout.RunningWorkflowRegistry;
import com.dify.infra.console.client.DifyWorkflowClient;
import com.dify.infra.console.request.DifyWorkflowRunRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Flux;
import reactor.test.StepVerifier;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LabWorkflowExecutionServiceTest {

    @Mock
    private ConsoleDraftSyncService consoleDraftSyncService;
    @Mock
    private DifyWorkflowClient difyWorkflowClient;
    @Mock
    private ExecutionClient executionClient;
    @Mock
    private StudentTaskProgressService progressService;
    @Mock
    private RunningWorkflowRegistry runningWorkflowRegistry;

    @Test
    void runStreamPersistsFailedTraceWhenDifyStreamErrors() {
        UUID userId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();
        UUID progressId = UUID.randomUUID();
        LabWorkflowExecutionService service = new LabWorkflowExecutionService(
                consoleDraftSyncService,
                difyWorkflowClient,
                executionClient,
                progressService,
                new ObjectMapper(),
                runningWorkflowRegistry
        );
        when(difyWorkflowClient.runWorkflowDraftFlux(eq("app-1"), any(DifyWorkflowRunRequest.class), eq("workflow")))
                .thenReturn(Flux.error(new IllegalStateException("stream failed")));

        StepVerifier.create(service.runStream(
                        "app-1",
                        "workflow",
                        Map.of("nodes", java.util.List.of()),
                        new DifyWorkflowRunRequest(),
                        userId,
                        taskId,
                        progressId,
                        Map.of("query", "hello"),
                        null,
                        null,
                        "EXPERIMENT"
                ))
                .expectErrorMessage("stream failed")
                .verify();

        ArgumentCaptor<ExecutionTraceDTO> traceCaptor = ArgumentCaptor.forClass(ExecutionTraceDTO.class);
        verify(executionClient, timeout(1000)).saveTrace(traceCaptor.capture());
        ExecutionTraceDTO trace = traceCaptor.getValue();
        assertThat(trace.getUserId()).isEqualTo(userId);
        assertThat(trace.getTaskId()).isEqualTo(taskId);
        assertThat(trace.getWorkflowId()).isEqualTo(progressId);
        assertThat(trace.getExecutionMode()).isEqualTo("EXPERIMENT");
        assertThat(trace.getStatus()).isEqualTo("FAILED");
    }
}
