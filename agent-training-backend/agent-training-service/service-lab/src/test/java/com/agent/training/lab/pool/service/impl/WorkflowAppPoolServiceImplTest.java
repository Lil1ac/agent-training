package com.agent.training.lab.pool.service.impl;

import com.agent.training.lab.common.lock.WorkflowRunLockManager;
import com.agent.training.lab.common.timeout.RunningWorkflowRegistry;
import com.agent.training.lab.pool.config.WorkflowAppPoolProperties;
import com.agent.training.lab.pool.entity.WorkflowAppPool;
import com.agent.training.lab.pool.mapper.WorkflowAppPoolAuditMapper;
import com.agent.training.lab.pool.mapper.WorkflowAppPoolMapper;
import com.agent.training.lab.pool.service.AppPoolQueueNotifyService;
import com.agent.training.lab.pool.service.AppPoolWaitQueueService;
import com.dify.infra.console.client.DifyAppClient;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WorkflowAppPoolServiceImplTest {

    @Test
    void releaseUsesReturningModeWithoutPreselectingSlot() {
        WorkflowAppPoolMapper mapper = mock(WorkflowAppPoolMapper.class);
        AppPoolWaitQueueService waitQueueService = mock(AppPoolWaitQueueService.class);
        AppPoolQueueNotifyService notifyService = mock(AppPoolQueueNotifyService.class);
        WorkflowAppPoolServiceImpl service = new WorkflowAppPoolServiceImpl(
                mapper,
                mock(WorkflowAppPoolAuditMapper.class),
                new WorkflowAppPoolProperties(),
                new SimpleMeterRegistry(),
                waitQueueService,
                notifyService,
                mock(ApplicationEventPublisher.class),
                mock(RunningWorkflowRegistry.class),
                mock(WorkflowRunLockManager.class),
                mock(DifyAppClient.class)
        );
        UUID userId = UUID.randomUUID();
        when(mapper.releaseOwnedReturningMode("app-1", userId)).thenReturn(WorkflowAppPool.APP_MODE_WORKFLOW);

        service.release("app-1", userId);

        verify(mapper).releaseOwnedReturningMode("app-1", userId);
        verify(mapper, never()).selectList(any());
        verify(waitQueueService).pollNextValidUser(WorkflowAppPool.APP_MODE_WORKFLOW);
    }
}
