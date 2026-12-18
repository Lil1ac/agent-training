package com.agent.training.lab.common.runtime;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 派发只推进数据库状态。节点执行器领取自己的租约后再执行，不在调度线程等待网络。 */
@Component
@RequiredArgsConstructor
public class WorkflowRunQueueDispatcher {
    private final WorkflowRunQueueStore queue;
    private final WorkflowRunQueueProperties settings;
    @Scheduled(fixedDelayString="${workflow.run.queue.relay-cleanup-ms:60000}")
    public void pruneRelay() { queue.pruneRelay(); }

    @Scheduled(fixedDelayString="${workflow.run.queue.poll-ms:200}")
    public void tick() {
        if (!queue.enabled()) return;
        for (int i=0;i<settings.getMaxActive();i++) {
            var claim=queue.claim();
            if (claim==null) break;
            // 领取后崩溃由队列租约恢复，过期持有者无法派发。
            queue.beginDispatch(claim);
        }
    }
}
