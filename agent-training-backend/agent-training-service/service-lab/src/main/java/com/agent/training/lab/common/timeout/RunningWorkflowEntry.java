package com.agent.training.lab.common.timeout;

import lombok.Data;

import java.util.UUID;

/**
 * 运行中的工作流登记项，用于超时熔断。
 */
@Data
public class RunningWorkflowEntry {
    private UUID userId;
    private UUID taskId;
    private long startTimeMs;
    private String difyTaskId;
    private String difyApiKey;
    private String appId;
    private String appMode;
}
