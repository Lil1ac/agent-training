package com.agent.training.execution.dto;

import lombok.Data;
import java.util.UUID;
import java.time.OffsetDateTime;

@Data
public class ExecutionTraceDTO {
    private UUID id;
    private UUID userId;
    private UUID taskId;
    /** 本次进度/运行使用的不可变任务发布版本；历史未知版本为 null。 */
    private UUID taskVersionId;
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
    /** 聊天工作流：会话 ID，同会话多轮共用一个 conversation_id */
    private String conversationId;
}
