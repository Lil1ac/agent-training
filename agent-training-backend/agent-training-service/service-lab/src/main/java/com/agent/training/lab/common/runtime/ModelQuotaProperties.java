package com.agent.training.lab.common.runtime;

import jakarta.annotation.PostConstruct;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** Lab 预约与引擎每次实际 LLM 调用共用窗口预算，token 按每次调用的配置估值预留。 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "workflow.run.model-quota")
public class ModelQuotaProperties {
    private boolean enabled;
    private String provider = "";
    private String model = "";
    private int windowSeconds = 60;
    private int maxRequests;
    private int maxTokens;
    private int estimatedTokens;

    private final WorkflowRunQueueProperties queue;

    public ModelQuotaProperties(WorkflowRunQueueProperties queue) {
        this.queue = queue;
    }

    @PostConstruct
    void validate() {
        if (enabled && (!queue.isEnabled() || provider.isBlank() || model.isBlank() || windowSeconds < 1
                || windowSeconds > 3600 || maxRequests < 1 || estimatedTokens < 1 || maxTokens < estimatedTokens)) {
            throw new IllegalStateException("模型共享配额需要启用队列、指定模型和有效的请求/token 窗口预算");
        }
    }
}
