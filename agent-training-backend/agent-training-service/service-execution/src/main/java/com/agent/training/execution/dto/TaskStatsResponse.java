package com.agent.training.execution.dto;

import lombok.Data;

@Data
public class TaskStatsResponse {
    private long total;
    private long succeeded;
    private long failed;
    private long stopped;
    private Double avgDurationMs;
    /** 满意数（用于教师端满意率排行） */
    private long satisfiedCount;

    public TaskStatsResponse(long total, long succeeded, long failed, long stopped, Double avgDurationMs) {
        this(total, succeeded, failed, stopped, avgDurationMs, 0L);
    }

    public TaskStatsResponse(long total, long succeeded, long failed, long stopped, Double avgDurationMs, long satisfiedCount) {
        this.total = total;
        this.succeeded = succeeded;
        this.failed = failed;
        this.stopped = stopped;
        this.avgDurationMs = avgDurationMs;
        this.satisfiedCount = satisfiedCount;
    }
}
