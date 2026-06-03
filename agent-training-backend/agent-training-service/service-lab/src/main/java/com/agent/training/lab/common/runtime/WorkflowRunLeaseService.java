package com.agent.training.lab.common.runtime;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.exception.PoolErrorCodes;
import com.agent.training.lab.common.WorkflowRunLockManager;
import com.agent.training.lab.common.timeout.RunningWorkflowEntry;
import com.agent.training.lab.common.timeout.RunningWorkflowRegistration;
import com.agent.training.lab.common.timeout.RunningWorkflowRegistry;
import com.agent.training.lab.pool.service.WorkflowAppPoolService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * 工作流运行租约服务：统一持有和释放「运行锁 + App 池槽位 + 运行登记」。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WorkflowRunLeaseService {

    private static final String RUNNING_ERROR_CODE = "workflow_running";
    private static final String RUNNING_MESSAGE = "用户正在执行其他工作流，请稍后重试";

    private final WorkflowRunLockManager workflowRunLockManager;
    private final WorkflowAppPoolService workflowAppPoolService;
    private final RunningWorkflowRegistry runningWorkflowRegistry;

    public WorkflowRunLease acquire(UUID userId, UUID taskId, String appMode, String difyApiKey) {
        if (runningWorkflowRegistry.isRunning(userId)) {
            throw new BusinessException(RUNNING_ERROR_CODE, RUNNING_MESSAGE);
        }
        String lockKey = workflowRunLockManager.lockKeyForUser(userId.toString());
        WorkflowRunLockManager.LockHandle lockHandle = workflowRunLockManager.tryAcquire(lockKey);
        if (lockHandle == null) {
            throw new BusinessException(RUNNING_ERROR_CODE, RUNNING_MESSAGE);
        }
        String appId = null;
        boolean registered = false;
        try {
            if (runningWorkflowRegistry.isRunning(userId)) {
                throw new BusinessException(RUNNING_ERROR_CODE, RUNNING_MESSAGE);
            }
            appId = workflowAppPoolService.allocate(userId, appMode);
            runningWorkflowRegistry.register(RunningWorkflowRegistration.builder()
                    .userId(userId)
                    .taskId(taskId)
                    .difyApiKey(difyApiKey)
                    .appId(appId)
                    .appMode(appMode)
                    .build());
            registered = true;
            String leasedAppId = appId;
            return new WorkflowRunLease(userId, taskId, leasedAppId, appMode,
                    () -> releaseResources(userId, leasedAppId, lockHandle));
        } catch (BusinessException e) {
            cleanupAcquireFailure(userId, appId, lockHandle, registered);
            throw e;
        } catch (Exception e) {
            cleanupAcquireFailure(userId, appId, lockHandle, registered);
            log.warn("获取工作流运行租约失败 userId={} taskId={}: {}", userId, taskId, e.getMessage());
            throw new BusinessException(PoolErrorCodes.APP_POOL_UNAVAILABLE, "暂无可用执行环境，请稍后重试");
        }
    }

    public boolean isRunning(UUID userId) {
        if (userId == null) {
            return false;
        }
        String lockKey = workflowRunLockManager.lockKeyForUser(userId.toString());
        return workflowRunLockManager.isLocked(lockKey) || runningWorkflowRegistry.isRunning(userId);
    }

    public void updateDifyTaskId(UUID userId, String difyTaskId) {
        runningWorkflowRegistry.updateDifyTaskId(userId, difyTaskId);
    }

    public void forceReleaseByUser(UUID userId, String reason) {
        if (userId == null) {
            return;
        }
        RunningWorkflowEntry entry = runningWorkflowRegistry.get(userId);
        try {
            if (entry != null && entry.getAppId() != null && !entry.getAppId().isBlank()) {
                workflowAppPoolService.release(entry.getAppId(), userId);
            }
        } catch (Exception e) {
            log.warn("强制释放运行租约池槽位失败 userId={} appId={} reason={}: {}",
                    userId, entry != null ? entry.getAppId() : null, reason, e.getMessage());
        } finally {
            runningWorkflowRegistry.unregister(userId);
            workflowRunLockManager.forceClearRunLockForUser(userId);
        }
    }

    private void cleanupAcquireFailure(UUID userId, String appId, WorkflowRunLockManager.LockHandle lockHandle, boolean registered) {
        if (appId != null && !appId.isBlank()) {
            safeReleasePool(appId, userId);
        }
        if (registered) {
            runningWorkflowRegistry.unregister(userId);
        }
        workflowRunLockManager.release(lockHandle);
    }

    private void releaseResources(UUID userId, String appId, WorkflowRunLockManager.LockHandle lockHandle) {
        try {
            safeReleasePool(appId, userId);
        } finally {
            runningWorkflowRegistry.unregister(userId);
            workflowRunLockManager.release(lockHandle);
        }
    }

    private void safeReleasePool(String appId, UUID userId) {
        if (appId == null || appId.isBlank()) {
            return;
        }
        try {
            workflowAppPoolService.release(appId, userId);
        } catch (Exception e) {
            log.warn("释放工作流 App 池槽位失败 userId={} appId={}: {}", userId, appId, e.getMessage());
        }
    }
}
