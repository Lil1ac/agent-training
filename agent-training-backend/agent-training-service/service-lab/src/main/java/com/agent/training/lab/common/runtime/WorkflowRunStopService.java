package com.agent.training.lab.common.runtime;

import com.agent.training.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.UUID;

/** 运行中的取消意图由持有租约的节点执行器读取，尚未执行的排队请求则直接结束。 */
@Service
@RequiredArgsConstructor
public class WorkflowRunStopService {
    private final WorkflowRunStore store;

    public WorkflowRun.Receipt request(UUID userId, UUID runId, String mode) {
        WorkflowRun run = store.find(runId, userId, mode);
        if (run == null) {
            throw new BusinessException("run_not_found", "未找到运行单");
        }
        store.requestStop(run.id());
        return store.find(runId, userId, mode).receipt();
    }

    /** 客户端断连和手动停止使用同一条幂等更新。 */
    public void onDisconnect(WorkflowRun run) {
        store.requestStop(run.id());
    }
}
