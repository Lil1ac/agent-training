package com.agent.training.lab.common.timeout;

import com.agent.training.lab.common.runtime.WorkflowRunLeaseService;
import com.dify.infra.app.workflow.run.client.DifyAppWorkflowClient;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class WorkflowTimeoutSchedulerTest {

    @Test
    void stopTimedOutRunsReleasesLeaseEvenWhenDifyTaskIdIsMissing() {
        RunningWorkflowRegistry registry = mock(RunningWorkflowRegistry.class);
        WorkflowRunTimeoutProperties properties = new WorkflowRunTimeoutProperties();
        properties.setTimeoutEnabled(true);
        properties.setTimeoutMinutes(5);
        DifyAppWorkflowClient difyAppWorkflowClient = mock(DifyAppWorkflowClient.class);
        WorkflowRunLeaseService leaseService = mock(WorkflowRunLeaseService.class);
        WorkflowTimeoutScheduler scheduler = new WorkflowTimeoutScheduler(
                registry,
                properties,
                difyAppWorkflowClient,
                leaseService
        );
        UUID userId = UUID.randomUUID();
        RunningWorkflowEntry entry = new RunningWorkflowEntry();
        entry.setUserId(userId);
        entry.setTaskId(UUID.randomUUID());
        entry.setAppId("app-1");
        entry.setAppMode("workflow");
        when(registry.listTimedOut(5)).thenReturn(List.of(entry));

        scheduler.stopTimedOutRuns();

        verify(leaseService).forceReleaseByUser(userId, "timeout");
        verifyNoInteractions(difyAppWorkflowClient);
    }
}
