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
    /** Bad Case 标记：logic_hallucination / retrieval_fail / format_error / timeout / other */
    private String badCaseTag;
    private UUID comparisonGroupId;
    /** 聊天工作流：会话 ID，同会话多轮共用一个 conversation_id */
    private String conversationId;
}
