package com.agent.training.lab.pool.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * 工作流 App 池配置：租约超时、僵死回收策略（大厂级池化）。
 */
@Data
@Component
@ConfigurationProperties(prefix = "workflow.pool")
public class WorkflowAppPoolProperties {

    /** 单次占用最大租约时长，超时视为僵死并回收（如 30m、1h） */
    private Duration maxLeaseDuration = Duration.ofMinutes(30);

    /** 定时回收任务执行间隔 */
    private Duration reclaimInterval = Duration.ofMinutes(10);

    /** 分配时若无空闲是否先尝试回收僵死再重试 */
    private boolean reclaimOnAllocate = true;
}
