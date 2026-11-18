package com.agent.training.lab.common.runtime;

import com.dify.infra.console.response.DifyWorkflowRunResponse;

import java.util.UUID;

/** 持久化的实训运行单。一个运行 ID 同时用作审计的幂等主键。 */
public record WorkflowRun(
        UUID id, long sequence, UUID progressId, UUID userId, UUID taskId, String mode,
        String requestHash, long graphRevision, Status status, String terminalEvent, boolean auditDelivered,
        boolean stopRequested, boolean stopCommandAccepted, UUID taskVersionId) {

    public WorkflowRun(UUID id, long sequence, UUID progressId, UUID userId, UUID taskId, String mode,
                       String requestHash, long graphRevision, Status status, String terminalEvent, boolean auditDelivered) {
        this(id, sequence, progressId, userId, taskId, mode, requestHash, graphRevision, status, terminalEvent,
                auditDelivered, false, false, null);
    }

    /** 兼容没有历史版本信息的既有调用；新运行从数据库读取明确版本。 */
    public WorkflowRun(UUID id, long sequence, UUID progressId, UUID userId, UUID taskId, String mode,
                       String requestHash, long graphRevision, Status status, String terminalEvent, boolean auditDelivered,
                       boolean stopRequested, boolean stopCommandAccepted) {
        this(id, sequence, progressId, userId, taskId, mode, requestHash, graphRevision, status, terminalEvent,
                auditDelivered, stopRequested, stopCommandAccepted, null);
    }

    public enum Status {
        QUEUED, CLAIMED, RUNNING, SUCCEEDED, FAILED, STOPPED, UNKNOWN
    }

    public record Admission(WorkflowRun run, boolean created) {}

    public record Receipt(UUID runId, Status status, long graphRevision, boolean auditDelivered,
                          boolean stopRequested, boolean stopCommandAccepted) {}

    public record BlockingResult(UUID runId, DifyWorkflowRunResponse response) {}

    public Receipt receipt() {
        return new Receipt(id, status, graphRevision, auditDelivered, stopRequested, stopCommandAccepted);
    }

    public String executionMode() {
        return "standard".equals(mode) ? "STANDARD" : "EXPERIMENT";
    }
}
