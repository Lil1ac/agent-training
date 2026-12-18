package com.agent.training.lab.common.runtime;


import java.util.UUID;

/** 持久化的实训运行单。一个运行 ID 同时用作审计的幂等主键。 */
public record WorkflowRun(
        UUID id, long sequence, UUID progressId, UUID userId, UUID taskId, String mode,
        String requestHash, long graphRevision, Status status, String terminalEvent, boolean auditDelivered,
        boolean stopRequested, UUID taskVersionId, UUID baseRunId) {

    /** 构造仅供审计或时间线展示的运行信息。 */
    public WorkflowRun(UUID id, long sequence, UUID progressId, UUID userId, UUID taskId, String mode,
                       String requestHash, long graphRevision, Status status, String terminalEvent, boolean auditDelivered) {
        this(id, sequence, progressId, userId, taskId, mode, requestHash, graphRevision, status, terminalEvent,
                auditDelivered, false, null, null);
    }
    public enum Status {
        QUEUED, CLAIMED, RUNNING, SUCCEEDED, FAILED, STOPPED, UNKNOWN
    }

    public record Admission(WorkflowRun run, boolean created) {}

    public record Receipt(UUID runId, Status status, long graphRevision, boolean auditDelivered,
                          boolean stopRequested) {}

    public record BlockingResult(UUID runId, WorkflowRunResponse response) {}

    public Receipt receipt() {
        return new Receipt(id, status, graphRevision, auditDelivered, stopRequested);
    }

    public String executionMode() {
        return "standard".equals(mode) ? "STANDARD" : "EXPERIMENT";
    }
}
