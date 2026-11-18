package com.agent.training.lab.common.runtime;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;

/** 默认关闭，迁移和容量预算确认后显式启用；所有 Lab 实例须使用相同上限。 */
@Data
@Validated
@Component
@ConfigurationProperties(prefix = "workflow.run.queue")
public class WorkflowRunQueueProperties {
    private boolean enabled;
    @Min(1) @Max(1000) private int maxWaiting = 32;
    @Min(1) @Max(64) private int maxActive = 4;
    @Min(1) @Max(3600) private int maxWaitSeconds = 60;
    @Min(1) @Max(60) private int claimSeconds = 5;
    @Min(10) @Max(100000) private int maxEventsPerRun = 10000;
    @Min(1024) @Max(67108864) private int maxEventBytesPerRun = 16777216;
}
