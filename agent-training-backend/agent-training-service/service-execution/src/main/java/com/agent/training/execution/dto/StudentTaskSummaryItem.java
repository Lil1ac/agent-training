package com.agent.training.execution.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * 教师端：按 (userId, taskId) 维度的执行汇总，用于「学生×任务」进度视图。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class StudentTaskSummaryItem {
    private UUID userId;
    private UUID taskId;
    private long runCount;
    private long succeededCount;
    private long failedCount;
    private long stoppedCount;
    /** 最近一次执行状态：SUCCEEDED / FAILED / STOPPED / RUNNING */
    private String lastRunStatus;
    private OffsetDateTime lastRunAt;
}
