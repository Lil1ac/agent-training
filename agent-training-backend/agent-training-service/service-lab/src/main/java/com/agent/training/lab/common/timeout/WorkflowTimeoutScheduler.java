package com.agent.training.lab.common.timeout;

import com.agent.training.lab.common.runtime.WorkflowRunLeaseService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 定时扫描运行中工作流，对超时的 run 释放本地租约。
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class WorkflowTimeoutScheduler {

    private final RunningWorkflowRegistry runningWorkflowRegistry;
    private final WorkflowRunTimeoutProperties timeoutProperties;
    private final WorkflowRunLeaseService workflowRunLeaseService;

    @Scheduled(fixedDelayString = "${workflow.run.timeout-check-interval-ms:120000}")
    public void stopTimedOutRuns() {
        if (!timeoutProperties.isTimeoutEnabled()) return;
        int timeoutMinutes = Math.max(1, timeoutProperties.getTimeoutMinutes());
        List<RunningWorkflowEntry> timedOut = runningWorkflowRegistry.listTimedOut(timeoutMinutes);
        for (RunningWorkflowEntry e : timedOut) {
            workflowRunLeaseService.forceReleaseByUser(e.getUserId(), "timeout");
            log.debug("超时熔断释放本地租约: userId={}", e.getUserId());
        }
    }
}
