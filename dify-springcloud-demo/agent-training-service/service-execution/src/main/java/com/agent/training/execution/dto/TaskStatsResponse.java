package com.agent.training.execution.dto;

import lombok.Data;

@Data
public class TaskStatsResponse {
    private long total;
    private long succeeded;
    private long failed;
    private long stopped;
    private Double avgDurationMs;

    public TaskStatsResponse(long total, long succeeded, long failed, long stopped, Double avgDurationMs) {
        this.total = total;
        this.succeeded = succeeded;
        this.failed = failed;
        this.stopped = stopped;
        this.avgDurationMs = avgDurationMs;
    }
}
