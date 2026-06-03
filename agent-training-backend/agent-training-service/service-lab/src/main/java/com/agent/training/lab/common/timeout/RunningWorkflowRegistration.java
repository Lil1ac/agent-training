package com.agent.training.lab.common.timeout;

import lombok.Builder;
import lombok.Data;

import java.util.UUID;

/**
 * 运行登记入参：把 Dify task、App 池槽位与用户运行态绑定在同一条 Redis 记录中。
 */
@Data
@Builder
public class RunningWorkflowRegistration {
    private UUID userId;
    private UUID taskId;
    private String difyApiKey;
    private String appId;
    private String appMode;
}
