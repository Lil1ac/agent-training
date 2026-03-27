package com.agent.training.lab.pool.dto;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class PoolQueueStats {
    private String appMode;
    private long queueSize;
    private long droppedCount;
}
