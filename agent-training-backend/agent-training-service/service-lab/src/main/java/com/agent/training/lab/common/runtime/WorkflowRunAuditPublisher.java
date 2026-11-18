package com.agent.training.lab.common.runtime;

import com.agent.training.execution.client.ExecutionClient;
import com.agent.training.execution.dto.ExecutionTraceDTO;
import com.agent.training.execution.dto.RunAuditNotice.Transport;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Slf4j
@Component
public class WorkflowRunAuditPublisher {

    private final WorkflowRunStore store;
    private final ExecutionClient executionClient;
    private final ObjectMapper mapper;
    private final RabbitAuditSender rabbit;

    public WorkflowRunAuditPublisher(WorkflowRunStore store, ExecutionClient executionClient, ObjectMapper mapper,
                                     @Value("${workflow.run.audit-transport:feign}") Transport transport,
                                     Optional<RabbitAuditSender> rabbit) {
        this.store = store;
        this.executionClient = executionClient;
        this.mapper = mapper;
        this.rabbit = transport == Transport.RABBITMQ ? rabbit.orElseThrow() : null;
    }

    @Scheduled(fixedDelayString = "${workflow.run.audit-poll-ms:1000}")
    void publishPending() {
        for (int i = 0; i < 16; i++) {
            if (!deliverOne(null)) {
                break;
            }
        }
    }

    @Scheduled(fixedDelayString = "${workflow.run.reconcile-poll-ms:30000}")
    void reconcileExpired() {
        store.markExpiredRunsUnknown();
    }

    /** 阻塞入口可即时尝试一次。失败时由持久化任务补偿。 */
    public void deliverNow(UUID runId) {
        // Rabbit 模式由后台补投；阻塞入口只等确定的运行终态。
        if (rabbit == null) deliverOne(runId);
    }

    private boolean deliverOne(UUID runId) {
        var claim = store.claimAudit(runId);
        if (claim == null) {
            return false;
        }
        try {
            if (rabbit != null) {
                rabbit.send(claim.runId(), claim.token());
                store.markAuditPublished(claim);
                return true;
            }
            var trace = mapper.readValue(claim.payload(), ExecutionTraceDTO.class);
            var saved = executionClient.saveTrace(trace);
            if (saved == null || !claim.runId().equals(saved.getId())) {
                throw new IllegalStateException("Execution service did not acknowledge the trace ID");
            }
            store.acknowledgeAudit(claim);
        } catch (Exception e) {
            log.warn("运行审计待重试 runId={}, attempts={}, cause={}",
                    claim.runId(), claim.attempts(), e.getClass().getSimpleName());
            if (rabbit == null) store.retryAudit(claim);
            else store.retryAudit(claim, 8);
        }
        return true;
    }
}
