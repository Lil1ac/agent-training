package com.agent.training.execution.dto;

import lombok.Data;

@Data
public class DashboardStatsResponse {
    /** 今日实验数 */
    private long todayCount;
    /** 总实验数（当前筛选下） */
    private long totalCount;
    /** 成功率 0–1，基于 succeeded/(succeeded+failed+stopped) */
    private Double successRate;
    /** 平均耗时 ms */
    private Double avgDurationMs;
    /** 平均 Token（从 parsed_logs.summary.total_tokens 聚合） */
    private Double avgTokens;
    /** 成功数（用于学生端状态分布饼图） */
    private long succeededCount;
    /** 失败数 */
    private long failedCount;
    /** 停止数 */
    private long stoppedCount;

    public DashboardStatsResponse(long todayCount, long totalCount, Double successRate,
                                  Double avgDurationMs, Double avgTokens,
                                  long succeededCount, long failedCount, long stoppedCount) {
        this.todayCount = todayCount;
        this.totalCount = totalCount;
        this.successRate = successRate;
        this.avgDurationMs = avgDurationMs;
        this.avgTokens = avgTokens;
        this.succeededCount = succeededCount;
        this.failedCount = failedCount;
        this.stoppedCount = stoppedCount;
    }

}
