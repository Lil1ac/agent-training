package com.agent.training.lab.common.console;

import com.agent.training.execution.dto.ExecutionTraceDTO;
import com.agent.training.lab.common.runtime.GraphSnapshotRunClient;
import com.agent.training.lab.common.runtime.WorkflowRun;
import com.agent.training.lab.common.runtime.WorkflowRunAuditPublisher;
import com.agent.training.lab.common.runtime.WorkflowRunStore;
import com.agent.training.lab.common.runtime.WorkflowRunStopService;
import com.dify.infra.console.request.DifyWorkflowRunRequest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;
import reactor.test.StepVerifier;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.never;
import static org.mockito.ArgumentMatchers.any;

@ExtendWith(MockitoExtension.class)
class LabWorkflowExecutionServiceTest {

    @Mock
    private WorkflowRunStore store;
    @Mock
    private WorkflowRunAuditPublisher publisher;
    @Mock
    private GraphSnapshotRunClient snapshotRunClient;
    @Mock
    private WorkflowRunStopService stopService;

    private final WorkflowRun run = new WorkflowRun(UUID.randomUUID(), 1, UUID.randomUUID(),
            UUID.randomUUID(), UUID.randomUUID(), "experiment", "fingerprint", 1,
            WorkflowRun.Status.RUNNING, null, false, false, false, UUID.randomUUID());
    private final Map<String, Object> graph = Map.of("nodes", java.util.List.of());
    private final DifyWorkflowRunRequest request = new DifyWorkflowRunRequest();

    @Test
    void directEngineEventsReachAudit() {
        var service = new LabWorkflowExecutionService(store, publisher, new ObjectMapper(), snapshotRunClient, stopService, null);
        var started = event("{\"event\":\"workflow_started\",\"data\":{\"id\":\"engine-run\"}}");
        var finished = event("{\"event\":\"workflow_finished\",\"data\":{\"id\":\"engine-run\",\"status\":\"succeeded\",\"outputs\":{}}}");
        when(snapshotRunClient.stream(graph, "workflow", request, run.userId(), run.taskId(), run.id()))
                .thenReturn(Flux.just(started, finished));

        StepVerifier.create(service.runStream(new WorkflowRun.Admission(run, true), "workflow", graph, request, Map.of()))
                .assertNext(receipt -> assertThat(receipt.event()).isEqualTo("run_receipt"))
                .expectNext(started, finished)
                .verifyComplete();

        ArgumentCaptor<ExecutionTraceDTO> trace = ArgumentCaptor.forClass(ExecutionTraceDTO.class);
        verify(store).recordTerminal(eq(run.id()), eq(WorkflowRun.Status.SUCCEEDED), eq(finished.data()), trace.capture());
        assertThat(trace.getValue().getId()).isEqualTo(run.id());
        assertThat(trace.getValue().getRunId()).isEqualTo("engine-run");
        assertThat(trace.getValue().getWorkflowId()).isEqualTo(run.progressId());
        assertThat(trace.getValue().getTaskVersionId()).isEqualTo(run.taskVersionId());
    }

    @ParameterizedTest
    @CsvSource({"workflow, loop", "workflow, iteration", "advanced-chat, loop", "advanced-chat, iteration"})
    void compositeNodeBoundariesAndOutputsReachAudit(String appMode, String nodeType) {
        var mapper = new ObjectMapper();
        var service = new LabWorkflowExecutionService(store, publisher, mapper, snapshotRunClient, stopService, null);
        var started = event("""
                {"event":"%s_started","data":{"id":"outer","node_id":"outer","inputs":{"items":[1]}}}
                """.formatted(nodeType));
        var next = event("""
                {"event":"%s_next","data":{"id":"outer","node_id":"outer","index":0}}
                """.formatted(nodeType));
        var child = event("""
                {"event":"node_finished","data":{"node_id":"child","index":1,"%s_id":"outer","status":"succeeded"}}
                """.formatted(nodeType));
        var completed = event("""
                {"event":"%s_completed","data":{"id":"outer","node_id":"outer","status":"succeeded","outputs":{"result":[2]}}}
                """.formatted(nodeType));
        var finished = event("""
                {"event":"workflow_finished","data":{"id":"engine-run","status":"succeeded","outputs":{}}}
                """);
        when(snapshotRunClient.stream(graph, appMode, request, run.userId(), run.taskId(), run.id()))
                .thenReturn(Flux.just(started, next, child, completed, finished));

        StepVerifier.create(service.runStream(new WorkflowRun.Admission(run, true), appMode, graph, request, Map.of()))
                .assertNext(receipt -> assertThat(receipt.event()).isEqualTo("run_receipt"))
                .expectNext(started, next, child, completed, finished)
                .verifyComplete();

        ArgumentCaptor<ExecutionTraceDTO> trace = ArgumentCaptor.forClass(ExecutionTraceDTO.class);
        verify(store).recordTerminal(eq(run.id()), eq(WorkflowRun.Status.SUCCEEDED), eq(finished.data()), trace.capture());
        JsonNode logs = mapper.valueToTree(trace.getValue().getParsedLogs());
        var steps = logs.path("steps");
        assertThat(steps).extracting(step -> List.of(step.path("event").asText(), step.path("node_id").asText()))
                .containsExactly(List.of(nodeType + "_started", "outer"), List.of("node_finished", "child"),
                        List.of("node_finished", "outer"), List.of("workflow_finished", ""));
        assertThat(steps.at("/0/inputs/items/0").asInt()).isEqualTo(1);
        assertThat(steps.at("/1/" + nodeType + "_id").asText()).isEqualTo("outer");
        assertThat(steps.at("/2/node_type").asText()).isEqualTo(nodeType);
        assertThat(steps.at("/2/outputs/result/0").asInt()).isEqualTo(2);
        assertThat(steps.at("/2/index").isMissingNode()).isTrue();
    }

    @Test
    void transportFailureWithoutEngineTerminalLeavesResultUnknown() {
        var service = new LabWorkflowExecutionService(store, publisher, new ObjectMapper(), snapshotRunClient, stopService, null);
        var started = event("{\"event\":\"workflow_started\",\"data\":{\"id\":\"engine-run\"}}");
        when(snapshotRunClient.stream(graph, "workflow", request, run.userId(), run.taskId(), run.id()))
                .thenReturn(Flux.concat(Flux.just(started), Flux.error(new IllegalStateException("stream failed"))));

        StepVerifier.create(service.runStream(new WorkflowRun.Admission(run, true), "workflow", graph, request, Map.of()))
                .assertNext(receipt -> assertThat(receipt.event()).isEqualTo("run_receipt"))
                .expectNext(started)
                .expectErrorMessage("stream failed")
                .verify();

        verify(store).markUnknown(run.id());
    }

    @Test
    void completedRequestReplaysTerminalForBothEntrypointsWithoutCallingDifyAgain() {
        var service = new LabWorkflowExecutionService(store, publisher, new ObjectMapper(), snapshotRunClient, stopService, null);
        String terminal = "{\"event\":\"workflow_finished\",\"data\":{\"id\":\"engine-run\",\"status\":\"succeeded\"}}";
        var finished = new WorkflowRun(run.id(), run.sequence(), run.progressId(), run.userId(), run.taskId(),
                run.mode(), run.requestHash(), run.graphRevision(), WorkflowRun.Status.SUCCEEDED, terminal, false);

        StepVerifier.create(service.replayStream(finished))
                .assertNext(receipt -> assertThat(receipt.data()).contains(run.id().toString(), "SUCCEEDED"))
                .assertNext(event -> assertThat(event.data()).isEqualTo(terminal))
                .verifyComplete();

        var blocking = service.replayBlocking(finished);
        assertThat(blocking.runId()).isEqualTo(run.id());
        assertThat(blocking.response().getStatus()).isEqualTo("succeeded");
        verifyNoInteractions(snapshotRunClient, store);
    }

    @Test
    void disconnectBeforeFirstDifyEventRequestsStopAndStillPersistsTerminal() {
        var service = new LabWorkflowExecutionService(store, publisher, new ObjectMapper(), snapshotRunClient, stopService, null);
        var upstream = Sinks.many().unicast().<ServerSentEvent<String>>onBackpressureBuffer();
        when(snapshotRunClient.stream(graph, "workflow", request, run.userId(), run.taskId(), run.id()))
                .thenReturn(upstream.asFlux());
        var subscription = service.runStream(new WorkflowRun.Admission(run, true), "workflow", graph, request, Map.of())
                .subscribe();
        subscription.dispose();
        verify(stopService, timeout(2000)).onDisconnect(run);
        upstream.tryEmitNext(event("{\"event\":\"workflow_started\",\"data\":{\"id\":\"engine-run\"}}"));
        upstream.tryEmitNext(event("{\"event\":\"workflow_finished\",\"data\":{\"id\":\"engine-run\",\"status\":\"stopped\"}}"));
        upstream.tryEmitComplete();
        verify(store, timeout(2000)).recordTerminal(eq(run.id()), eq(WorkflowRun.Status.STOPPED), any(), any());
        verify(store, never()).markUnknown(any());
    }

    private static ServerSentEvent<String> event(String data) {
        return ServerSentEvent.builder(data).build();
    }

    @Test
    void explicitCapacityRefusalRequeuesWithoutPersistingAFakeTerminal() {
        var service = new LabWorkflowExecutionService(store, publisher, new ObjectMapper(), snapshotRunClient, stopService, null);
        var retry = org.mockito.Mockito.mock(Runnable.class);
        when(snapshotRunClient.stream(graph, "workflow", request, run.userId(), run.taskId(), run.id()))
                .thenReturn(Flux.just(event("{\"event\":\"error\",\"code\":\"runtime_busy\"}")));
        StepVerifier.create(service.runClaimedStream(run, "workflow", graph, request, Map.of(), retry))
                .assertNext(receipt -> assertThat(receipt.event()).isEqualTo("run_receipt"))
                .verifyComplete();
        verify(retry).run();
        verifyNoInteractions(store);
    }

    @Test
    void refusalAfterEngineStartedMustNotReexecuteSideEffects() {
        var service = new LabWorkflowExecutionService(store, publisher, new ObjectMapper(), snapshotRunClient, stopService, null);
        var retry = org.mockito.Mockito.mock(Runnable.class);
        when(snapshotRunClient.stream(graph, "workflow", request, run.userId(), run.taskId(), run.id()))
                .thenReturn(Flux.just(event("{\"event\":\"workflow_started\",\"data\":{\"id\":\"engine-run\"}}"),
                        event("{\"event\":\"error\",\"code\":\"runtime_busy\"}")));
        service.runClaimedStream(run, "workflow", graph, request, Map.of(), retry).collectList().block();
        verifyNoInteractions(retry);
    }
}
