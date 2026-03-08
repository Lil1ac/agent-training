package com.agent.training.lab.common.timeout;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 工作流运行超时熔断配置。
 */
@Data
@Component
@ConfigurationProperties(prefix = "workflow.run")
public class WorkflowRunTimeoutProperties {

    /** 单次 run 最大允许时长（分钟），超时由定时任务调用 Dify stop。默认 30。 */
    private int timeoutMinutes = 30;

    /** 是否启用超时熔断定时任务。 */
    private boolean timeoutEnabled = true;
}
