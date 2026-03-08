package com.agent.training.execution.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 教师工作台概览：KPI 聚合 + 近 N 日趋势 + 任务列表（含每任务执行统计）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class TeacherOverviewResponse {
    private int taskCount;
    private int publishedCount;
    private long totalRuns;
    private Double successRate;
    private long todayCount;
    private List<DailyStatItem> dailyStats;
    private List<TaskOverviewItem> tasks;
}
