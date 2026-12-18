package com.agent.training.lab.common.console;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.lab.common.runtime.WorkflowRun;
import com.agent.training.lab.common.runtime.WorkflowRunAuditPublisher;
import com.agent.training.lab.common.runtime.WorkflowRunQueueStream;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;
import reactor.test.StepVerifier;

import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class LabWorkflowExecutionServiceTest {
    private final WorkflowRunQueueStream events = mock(WorkflowRunQueueStream.class);
    private final WorkflowRunAuditPublisher publisher = mock(WorkflowRunAuditPublisher.class);
    private final LabWorkflowExecutionService service = new LabWorkflowExecutionService(publisher, new ObjectMapper(), events);
    private final WorkflowRun run = new WorkflowRun(UUID.randomUUID(), 1, UUID.randomUUID(), UUID.randomUUID(),
            UUID.randomUUID(), "standard", "hash", 1L, WorkflowRun.Status.RUNNING, null, false);

    @Test
    void completedRunReplaysStoredTerminalWithoutSubscribingToLiveEvents() {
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
        verifyNoInteractions(events);
        verify(publisher).deliverNow(run.id());
    }

    @Test
    void activeRunNeedsAConfirmedTerminalBeforePublishingAudit() {
        when(events.observe(run)).thenReturn(Flux.just(ServerSentEvent.builder(
                "{\"event\":\"node_finished\",\"data\":{\"status\":\"succeeded\"}}").build()));
        assertThatThrownBy(() -> service.replayBlocking(run)).isInstanceOfSatisfying(BusinessException.class,
                error -> assertThat(error.getErrorCode()).isEqualTo("run_result_unknown"));
        verifyNoInteractions(publisher);
    }

    @Test
    void queuedTimeoutReplaysAsErrorForBothEntrypoints() {
        String error = "{\"event\":\"error\",\"code\":\"run_queue_timeout\",\"message\":\"排队超时\"}";
        var timedOut = new WorkflowRun(run.id(), run.sequence(), run.progressId(), run.userId(), run.taskId(),
                run.mode(), run.requestHash(), run.graphRevision(), WorkflowRun.Status.FAILED, error, false);
        StepVerifier.create(service.replayStream(timedOut)).expectNextCount(1)
                .assertNext(event -> assertThat(event.event()).isEqualTo("error")).verifyComplete();
        assertThatThrownBy(() -> service.replayBlocking(timedOut)).isInstanceOfSatisfying(BusinessException.class,
                failure -> assertThat(failure.getErrorCode()).isEqualTo("run_queue_timeout"));
        verifyNoInteractions(events, publisher);
    }
}
