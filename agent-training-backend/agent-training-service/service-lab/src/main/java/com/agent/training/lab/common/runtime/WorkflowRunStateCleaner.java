package com.agent.training.lab.common.runtime;

import com.agent.training.lab.common.WorkflowRunLockManager;
import com.agent.training.lab.common.timeout.RunningWorkflowRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

/**
 * 仅清理 Redis 运行态，不触碰 App 池库存；供池回收/强制释放后的三源补偿使用。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WorkflowRunStateCleaner {

    private final RunningWorkflowRegistry runningWorkflowRegistry;
    private final WorkflowRunLockManager workflowRunLockManager;

    public void clearForUsers(List<UUID> userIds, String reason) {
        if (userIds == null || userIds.isEmpty()) {
            return;
        }
        for (UUID userId : userIds) {
            clearForUser(userId, reason);
        }
    }

    public void clearForUser(UUID userId, String reason) {
        if (userId == null) {
            return;
        }
        runningWorkflowRegistry.unregister(userId);
        workflowRunLockManager.forceClearRunLockForUser(userId);
        log.debug("清理工作流运行态 userId={} reason={}", userId, reason);
    }
}
