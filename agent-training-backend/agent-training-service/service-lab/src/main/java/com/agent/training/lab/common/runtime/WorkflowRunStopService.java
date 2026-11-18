package com.agent.training.lab.common.runtime;

import com.agent.training.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.UUID;

/** 停止是可重投的意图。发送成功仅代表引擎接受命令，终态由事件观察者写入。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WorkflowRunStopService {
    private final WorkflowRunStore store;
    private final GraphSnapshotRunClient client;

    public WorkflowRun.Receipt request(UUID userId, UUID runId, String mode) {
        WorkflowRun run = store.find(runId, userId, mode);
        if (run == null) {
            throw new BusinessException("run_not_found", "未找到运行单");
        }
        store.requestStop(run.id());
        deliver(run.id());
        return store.find(runId, userId, mode).receipt();
    }

    /** HTTP 响应写失败后仍保留上游观察，后台协作停止并收集终态。 */
    public void onDisconnect(WorkflowRun run) {
        store.requestStop(run.id());
        deliver(run.id());
    }

    @Scheduled(fixedDelayString = "${workflow.run.stop-poll-ms:1000}")
    void retryPending() {
        for (int i = 0; i < 16 && deliver(null); i++) {
            // 每次领取有五秒重试间隔，远程调用不占用数据库锁。
        }
    }

    private boolean deliver(UUID id) {
        WorkflowRun run = store.claimStop(id);
        if (run == null) return false;
        try {
            if (client.stop(run.userId(), run.taskId(), run.id().toString())) {
                store.acknowledgeStop(run.id());
            }
        } catch (Exception error) {
            log.warn("停止命令待重试 runId={}, cause={}", run.id(), error.getClass().getSimpleName());
        }
        return true;
    }
}
