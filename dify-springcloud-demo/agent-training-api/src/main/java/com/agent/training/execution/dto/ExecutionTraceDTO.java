package com.agent.training.execution.dto;

import lombok.Data;
import java.util.UUID;
import java.time.OffsetDateTime;

@Data
public class ExecutionTraceDTO {
    private UUID id;
    private UUID userId;
    private UUID taskId;
    private UUID workflowId;
    private UUID standardStateId;
    private String runId;
    /**
     * 执行模式：STANDARD | EXPERIMENT
     */
    private String executionMode;
    private String status;
    private Long durationMs;
    private Object inputs;
    private Object outputs;
    private Object parsedLogs;
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;
    private UUID comparisonGroupId;
    /** 聊天工作流：会话 ID，同会话多轮共用一个 conversation_id */
    private String conversationId;
}
