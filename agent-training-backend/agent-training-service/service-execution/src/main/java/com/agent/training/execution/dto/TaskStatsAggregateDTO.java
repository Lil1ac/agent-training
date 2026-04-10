package com.agent.training.execution.dto;

import lombok.Data;

/**
 * SQL 聚合结果 DTO（替代 Map<String,Object>，避免 JacksonTypeHandler 全局注册干扰）
 */
@Data
public class TaskStatsAggregateDTO {
    private String taskId;
    private long totalCount;
    private long succeededCount;
    private long failedCount;
    private long stoppedCount;
    private long todayCount;
    private Double avgDurationMs;
    private Double avgTokens;
    private long satisfiedCount;
}
