package com.agent.training.lab.common.runtime;

import lombok.Getter;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 一次工作流运行持有的资源租约：用户运行锁、池槽位和 Redis 运行登记必须一起释放。
 */
@Getter
public final class WorkflowRunLease implements AutoCloseable {

    private final UUID userId;
    private final UUID taskId;
    private final String appId;
    private final String appMode;
    private final Runnable releaseAction;
    private final AtomicBoolean released = new AtomicBoolean(false);

    WorkflowRunLease(UUID userId, UUID taskId, String appId, String appMode, Runnable releaseAction) {
        this.userId = userId;
        this.taskId = taskId;
        this.appId = appId;
        this.appMode = appMode;
        this.releaseAction = releaseAction;
    }

    /**
     * 幂等释放：SSE complete、cancel、error 和外层异常补偿可能同时触发，只允许真正释放一次。
     */
    public void release() {
        if (released.compareAndSet(false, true) && releaseAction != null) {
            releaseAction.run();
        }
    }

    @Override
    public void close() {
        release();
    }
}
