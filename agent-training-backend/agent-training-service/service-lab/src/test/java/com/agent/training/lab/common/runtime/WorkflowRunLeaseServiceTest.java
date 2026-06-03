package com.agent.training.lab.common.runtime;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.exception.PoolErrorCodes;
import com.agent.training.lab.common.WorkflowRunLockManager;
import com.agent.training.lab.common.timeout.RunningWorkflowEntry;
import com.agent.training.lab.common.timeout.RunningWorkflowRegistration;
import com.agent.training.lab.common.timeout.RunningWorkflowRegistry;
import com.agent.training.lab.pool.service.WorkflowAppPoolService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WorkflowRunLeaseServiceTest {

    @Mock
    private WorkflowRunLockManager lockManager;
    @Mock
    private WorkflowAppPoolService poolService;
    @Mock
    private RunningWorkflowRegistry registry;

    @Test
    void acquireRegistersLeaseAndReleaseIsIdempotent() {
        UUID userId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();
        WorkflowRunLockManager.LockHandle lockHandle = mock(WorkflowRunLockManager.LockHandle.class);
        WorkflowRunLeaseService service = new WorkflowRunLeaseService(lockManager, poolService, registry);

        when(lockManager.lockKeyForUser(userId.toString())).thenReturn("lock:" + userId);
        when(lockManager.tryAcquire("lock:" + userId)).thenReturn(lockHandle);
        when(poolService.allocate(userId, "workflow")).thenReturn("app-1");

        WorkflowRunLease lease = service.acquire(userId, taskId, "workflow", "api-key");

        assertThat(lease.getAppId()).isEqualTo("app-1");
        assertThat(lease.getAppMode()).isEqualTo("workflow");
        ArgumentCaptor<RunningWorkflowRegistration> registrationCaptor =
                ArgumentCaptor.forClass(RunningWorkflowRegistration.class);
        verify(registry).register(registrationCaptor.capture());
        RunningWorkflowRegistration registration = registrationCaptor.getValue();
        assertThat(registration.getUserId()).isEqualTo(userId);
        assertThat(registration.getTaskId()).isEqualTo(taskId);
        assertThat(registration.getDifyApiKey()).isEqualTo("api-key");
        assertThat(registration.getAppId()).isEqualTo("app-1");
        assertThat(registration.getAppMode()).isEqualTo("workflow");

        lease.release();
        lease.release();

        verify(poolService, times(1)).release("app-1", userId);
        verify(registry, times(1)).unregister(userId);
        verify(lockManager, times(1)).release(lockHandle);
    }

    @Test
    void acquireReleasesRunLockWhenPoolQueuesRequest() {
        UUID userId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();
        WorkflowRunLockManager.LockHandle lockHandle = mock(WorkflowRunLockManager.LockHandle.class);
        WorkflowRunLeaseService service = new WorkflowRunLeaseService(lockManager, poolService, registry);

        when(lockManager.lockKeyForUser(userId.toString())).thenReturn("lock:" + userId);
        when(lockManager.tryAcquire("lock:" + userId)).thenReturn(lockHandle);
        when(poolService.allocate(userId, "workflow"))
                .thenThrow(new BusinessException(PoolErrorCodes.APP_POOL_QUEUED, "queued"));

        assertThatThrownBy(() -> service.acquire(userId, taskId, "workflow", "api-key"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(PoolErrorCodes.APP_POOL_QUEUED);

        verify(lockManager).release(lockHandle);
        verify(registry, never()).register(any());
        verify(poolService, never()).release(any(), any());
    }

    @Test
    void acquireDoesNotUnregisterExistingRunWhenSecondRunningCheckFails() {
        UUID userId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();
        WorkflowRunLockManager.LockHandle lockHandle = mock(WorkflowRunLockManager.LockHandle.class);
        WorkflowRunLeaseService service = new WorkflowRunLeaseService(lockManager, poolService, registry);

        when(registry.isRunning(userId)).thenReturn(false, true);
        when(lockManager.lockKeyForUser(userId.toString())).thenReturn("lock:" + userId);
        when(lockManager.tryAcquire("lock:" + userId)).thenReturn(lockHandle);

        assertThatThrownBy(() -> service.acquire(userId, taskId, "workflow", "api-key"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo("workflow_running");

        verify(lockManager).release(lockHandle);
        verify(registry, never()).unregister(userId);
        verify(poolService, never()).allocate(any(), any());
    }

    @Test
    void forceReleaseByUserReleasesPoolSlotFromRegistryEntry() {
        UUID userId = UUID.randomUUID();
        WorkflowRunLeaseService service = new WorkflowRunLeaseService(lockManager, poolService, registry);
        RunningWorkflowEntry entry = new RunningWorkflowEntry();
        entry.setUserId(userId);
        entry.setAppId("app-1");
        entry.setAppMode("advanced-chat");
        when(registry.get(userId)).thenReturn(entry);

        service.forceReleaseByUser(userId, "timeout");

        verify(poolService).release("app-1", userId);
        verify(registry).unregister(userId);
        verify(lockManager).forceClearRunLockForUser(userId);
    }
}
