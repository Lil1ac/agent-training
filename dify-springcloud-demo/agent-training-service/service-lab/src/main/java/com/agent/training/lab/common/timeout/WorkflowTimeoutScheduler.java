package com.agent.training.lab.common.timeout;

import com.dify.infra.app.workflow.run.client.DifyAppWorkflowClient;
import com.dify.infra.app.workflow.run.dto.StopTaskRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 定时扫描运行中工作流，对超时的 run 调用 Dify stop 并注销登记。
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class WorkflowTimeoutScheduler {

    private final RunningWorkflowRegistry runningWorkflowRegistry;
    private final WorkflowRunTimeoutProperties timeoutProperties;
    private final DifyAppWorkflowClient difyAppWorkflowClient;

    @Scheduled(fixedDelayString = "${workflow.run.timeout-check-interval-ms:120000}")
    public void stopTimedOutRuns() {
        if (!timeoutProperties.isTimeoutEnabled()) return;
        int timeoutMinutes = Math.max(1, timeoutProperties.getTimeoutMinutes());
        List<RunningWorkflowEntry> timedOut = runningWorkflowRegistry.listTimedOut(timeoutMinutes);
        for (RunningWorkflowEntry e : timedOut) {
            if (e.getDifyTaskId() == null || e.getDifyTaskId().isBlank() || e.getDifyApiKey() == null || e.getDifyApiKey().isBlank()) {
                runningWorkflowRegistry.unregister(e.getUserId());
                log.debug("超时任务无 difyTaskId 或 apiKey，仅注销: userId={}", e.getUserId());
                continue;
            }
            try {
                StopTaskRequest req = new StopTaskRequest();
                req.setUser(e.getUserId().toString());
                difyAppWorkflowClient.stopWorkflowTaskBlocking(e.getDifyApiKey(), e.getDifyTaskId(), req);
                log.info("超时熔断已停止 run: userId={}, taskId={}, difyTaskId={}", e.getUserId(), e.getTaskId(), e.getDifyTaskId());
            } catch (Exception ex) {
                log.warn("超时熔断调用 stop 失败: userId={}, difyTaskId={}, error={}", e.getUserId(), e.getDifyTaskId(), ex.getMessage());
            } finally {
                runningWorkflowRegistry.unregister(e.getUserId());
            }
        }
    }
}
