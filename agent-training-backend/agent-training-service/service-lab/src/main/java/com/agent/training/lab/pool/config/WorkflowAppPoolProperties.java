package com.agent.training.lab.pool.config;

import jakarta.annotation.PostConstruct;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * 工作流 App 池配置：租约超时、僵死回收策略（大厂级池化）。
 */
@Data
@Slf4j
@Component
@ConfigurationProperties(prefix = "workflow.pool")
public class WorkflowAppPoolProperties {

    /** 单次占用最大租约时长，超时视为僵死并回收（如 30m、1h） */
    private Duration maxLeaseDuration = Duration.ofMinutes(30);

    /** 定时回收任务执行间隔 */
    private Duration reclaimInterval = Duration.ofMinutes(10);

    /** 分配时若无空闲是否先尝试回收僵死再重试 */
    private boolean reclaimOnAllocate = true;

    /** 分配时最大重试次数（0 表示不重试，保持当前立即失败行为） */
    private int allocateMaxRetries = 0;

    /** 分配重试间隔 */
    private Duration allocateRetryDelay = Duration.ofSeconds(2);

    /** 分配总超时（从第一次尝试开始到放弃的上限） */
    private Duration allocateTimeout = Duration.ofSeconds(30);

    /** 池耗尽时是否进入排队队列（Redis） */
    private boolean queueEnabled = true;

    /** 排队请求最大保留时长，超时后自动失效 */
    private Duration queueTimeout = Duration.ofSeconds(60);

    @PostConstruct
    public void validate() {
        if (reclaimInterval != null && maxLeaseDuration != null && reclaimInterval.compareTo(maxLeaseDuration) >= 0) {
            log.warn("workflow.pool: reclaimInterval ({}) 应小于 maxLeaseDuration ({})，否则僵死回收可能不及时",
                    reclaimInterval, maxLeaseDuration);
        }
        if (allocateMaxRetries > 0) {
            if (allocateRetryDelay == null || allocateRetryDelay.isZero() || allocateRetryDelay.isNegative()) {
                throw new IllegalStateException("workflow.pool.allocate-retry-delay 必须大于 0 当 allocateMaxRetries > 0");
            }
            if (allocateTimeout == null || allocateTimeout.isZero() || allocateTimeout.isNegative()) {
                throw new IllegalStateException("workflow.pool.allocate-timeout 必须大于 0 当 allocateMaxRetries > 0");
            }
        }
        if (queueEnabled && (queueTimeout == null || queueTimeout.isZero() || queueTimeout.isNegative())) {
            throw new IllegalStateException("workflow.pool.queue-timeout 必须大于 0 当 queueEnabled=true");
        }
    }
}
