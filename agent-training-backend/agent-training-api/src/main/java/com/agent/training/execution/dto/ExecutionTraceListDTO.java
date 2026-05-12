package com.agent.training.execution.dto;

import lombok.Data;
import java.util.UUID;
import java.time.OffsetDateTime;

/**
 * 执行轨迹列表 DTO（轻量级，列表接口使用）
 * 不包含 inputs、outputs、parsedLogs 等大字段，预计算 inputPreview、totalTokens、runIdShort
 */
@Data
public class ExecutionTraceListDTO {
    private UUID id;
    private UUID userId;
    private UUID taskId;
    private UUID workflowId;
    private String runId;
    private String executionMode;
    private String status;
    private Long durationMs;
    private OffsetDateTime createdAt;
    private String feedback;
    private String badCaseTag;
    private UUID comparisonGroupId;
    private String conversationId;
    /** 预计算的输入预览文本（用于列表展示） */
    private String inputPreview;
    /** 预计算的输出预览文本（用于聊天工作流会话列表/对话记录展示） */
    private String outputPreview;
    /** 预计算的总 Token 数（用于列表展示） */
    private Long totalTokens;
    /** 预计算的 runId 短版本（取前8位，用于列表展示） */
    private String runIdShort;
}