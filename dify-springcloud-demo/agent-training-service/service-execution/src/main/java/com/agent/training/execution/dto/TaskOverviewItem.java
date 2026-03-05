package com.agent.training.execution.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

/**
 * 教师工作台概览：单任务摘要（名称、发布状态、执行统计）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class TaskOverviewItem {
    private UUID taskId;
    private String taskName;
    private String publishStatus;
    private long total;
    private long succeeded;
    private long failed;
    private long stopped;
    private Double avgDurationMs;
    private long satisfiedCount;
}
