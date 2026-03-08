package com.agent.training.lab.pool.service.impl;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.lab.pool.config.WorkflowAppPoolProperties;
import com.agent.training.lab.pool.dto.PoolSlotDTO;
import com.agent.training.lab.pool.dto.PoolStats;
import com.agent.training.lab.pool.entity.WorkflowAppPool;
import com.agent.training.lab.pool.mapper.WorkflowAppPoolMapper;
import com.agent.training.lab.pool.service.WorkflowAppPoolService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import jakarta.annotation.PostConstruct;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

/**
 * 工作流 App 池实现：大厂级池化思路。
 * <ul>
 *   <li>租约超时：超过 maxLeaseDuration 的占用视为僵死，可被回收</li>
 *   <li>分配时回收：无空闲时先尝试回收僵死再重试</li>
 *   <li>定时回收：按 reclaimInterval 周期回收僵死槽位，避免长期占用不释放</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WorkflowAppPoolServiceImpl implements WorkflowAppPoolService {

    private static final String METRIC_POOL = "workflow.app.pool";
    private static final String TAG_APP_MODE = "app_mode";
    private static final String TAG_STATUS = "status";
    private static final String TAG_RESULT = "result";

    private final WorkflowAppPoolMapper workflowAppPoolMapper;
    private final WorkflowAppPoolProperties poolProperties;
    private final MeterRegistry meterRegistry;

    // 缓存各 mode 的 idle/busy 数量，供 gauge 使用，由定时任务刷新
    private final AtomicInteger cachedIdleWorkflow = new AtomicInteger(0);
    private final AtomicInteger cachedBusyWorkflow = new AtomicInteger(0);
    private final AtomicInteger cachedIdleAdvancedChat = new AtomicInteger(0);
    private final AtomicInteger cachedBusyAdvancedChat = new AtomicInteger(0);

    @PostConstruct
    public void registerGauges() {
        Gauge.builder(METRIC_POOL + ".size", cachedIdleWorkflow, AtomicInteger::get)
                .tag(TAG_APP_MODE, WorkflowAppPool.APP_MODE_WORKFLOW).tag(TAG_STATUS, WorkflowAppPool.STATUS_IDLE)
                .register(meterRegistry);
        Gauge.builder(METRIC_POOL + ".size", cachedBusyWorkflow, AtomicInteger::get)
                .tag(TAG_APP_MODE, WorkflowAppPool.APP_MODE_WORKFLOW).tag(TAG_STATUS, WorkflowAppPool.STATUS_BUSY)
                .register(meterRegistry);
        Gauge.builder(METRIC_POOL + ".size", cachedIdleAdvancedChat, AtomicInteger::get)
                .tag(TAG_APP_MODE, WorkflowAppPool.APP_MODE_ADVANCED_CHAT).tag(TAG_STATUS, WorkflowAppPool.STATUS_IDLE)
                .register(meterRegistry);
        Gauge.builder(METRIC_POOL + ".size", cachedBusyAdvancedChat, AtomicInteger::get)
                .tag(TAG_APP_MODE, WorkflowAppPool.APP_MODE_ADVANCED_CHAT).tag(TAG_STATUS, WorkflowAppPool.STATUS_BUSY)
                .register(meterRegistry);
    }

    /** 刷新池规模缓存，供 gauge 与定时任务调用 */
    void refreshPoolSizeCache() {
        cachedIdleWorkflow.set(workflowAppPoolMapper.countByModeAndStatus(WorkflowAppPool.APP_MODE_WORKFLOW, WorkflowAppPool.STATUS_IDLE));
        cachedBusyWorkflow.set(workflowAppPoolMapper.countByModeAndStatus(WorkflowAppPool.APP_MODE_WORKFLOW, WorkflowAppPool.STATUS_BUSY));
        cachedIdleAdvancedChat.set(workflowAppPoolMapper.countByModeAndStatus(WorkflowAppPool.APP_MODE_ADVANCED_CHAT, WorkflowAppPool.STATUS_IDLE));
        cachedBusyAdvancedChat.set(workflowAppPoolMapper.countByModeAndStatus(WorkflowAppPool.APP_MODE_ADVANCED_CHAT, WorkflowAppPool.STATUS_BUSY));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String allocate(UUID lockedByUserId, String appMode) {
        String mode = (appMode != null && !appMode.isBlank()) ? appMode : WorkflowAppPool.APP_MODE_WORKFLOW;
        Timer.Sample sample = Timer.start(meterRegistry);
        try {
            String appId = doAllocate(lockedByUserId, mode);
            sample.stop(meterRegistry.timer(METRIC_POOL + ".allocate.duration", TAG_APP_MODE, mode));
            Counter.builder(METRIC_POOL + ".allocate.total")
                    .tag(TAG_APP_MODE, mode)
                    .tag(TAG_RESULT, "success")
                    .register(meterRegistry)
                    .increment();
            return appId;
        } catch (BusinessException e) {
            sample.stop(meterRegistry.timer(METRIC_POOL + ".allocate.duration", TAG_APP_MODE, mode));
            String result = (e.getMessage() != null && e.getMessage().contains("暂无空闲")) ? "failure_exhausted" : "failure_other";
            Counter.builder(METRIC_POOL + ".allocate.total")
                    .tag(TAG_APP_MODE, mode)
                    .tag(TAG_RESULT, result)
                    .register(meterRegistry)
                    .increment();
            throw e;
        } catch (Exception e) {
            sample.stop(meterRegistry.timer(METRIC_POOL + ".allocate.duration", TAG_APP_MODE, mode));
            Counter.builder(METRIC_POOL + ".allocate.total")
                    .tag(TAG_APP_MODE, mode)
                    .tag(TAG_RESULT, "failure_other")
                    .register(meterRegistry)
                    .increment();
            throw e;
        }
    }

    private String doAllocate(UUID lockedByUserId, String mode) {
        long deadlineNanos = poolProperties.getAllocateMaxRetries() > 0 && poolProperties.getAllocateTimeout() != null
                ? System.nanoTime() + poolProperties.getAllocateTimeout().toNanos()
                : Long.MAX_VALUE;
        int attempts = 0;
        int maxAttempts = 1 + Math.max(0, poolProperties.getAllocateMaxRetries());

        while (attempts < maxAttempts) {
            if (System.nanoTime() > deadlineNanos) {
                break;
            }
            WorkflowAppPool row = tryAllocateOne(mode);
            if (row == null && poolProperties.isReclaimOnAllocate()) {
                OffsetDateTime staleThreshold = OffsetDateTime.now().minus(poolProperties.getMaxLeaseDuration());
                int reclaimed = workflowAppPoolMapper.reclaimStaleBusySlots(mode, staleThreshold);
                if (reclaimed > 0) {
                    log.info("池分配前回收僵死槽位 app_mode={} reclaimed={}", mode, reclaimed);
                    recordReclaimCounter(mode, reclaimed);
                }
                row = tryAllocateOne(mode);
            }
            if (row != null) {
                LambdaUpdateWrapper<WorkflowAppPool> update = new LambdaUpdateWrapper<WorkflowAppPool>()
                        .eq(WorkflowAppPool::getId, row.getId())
                        .set(WorkflowAppPool::getStatus, WorkflowAppPool.STATUS_BUSY)
                        .set(WorkflowAppPool::getLockedAt, OffsetDateTime.now())
                        .set(WorkflowAppPool::getLockedByUserId, lockedByUserId);
                workflowAppPoolMapper.update(null, update);
                log.debug("池分配 app_id={} app_mode={} lockedBy={}", row.getAppId(), mode, lockedByUserId);
                refreshPoolSizeCache();
                return row.getAppId();
            }
            attempts++;
            if (attempts < maxAttempts && poolProperties.getAllocateRetryDelay() != null && !poolProperties.getAllocateRetryDelay().isZero()) {
                try {
                    Thread.sleep(poolProperties.getAllocateRetryDelay().toMillis());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new BusinessException("workflow_pool_interrupted", "分配被中断");
                }
            }
        }
        throw new BusinessException("workflow_pool_exhausted", "工作流 App 池（" + mode + "）暂无空闲，请稍后重试");
    }

    private void recordReclaimCounter(String mode, int reclaimed) {
        Counter.builder(METRIC_POOL + ".reclaim.total")
                .tag(TAG_APP_MODE, mode)
                .register(meterRegistry)
                .increment(reclaimed);
    }

    private WorkflowAppPool tryAllocateOne(String mode) {
        return workflowAppPoolMapper.selectOneIdleForUpdateSkipLocked(mode);
    }

    /**
     * 定时回收超时未释放的占用，避免因异常/断连导致槽位永久占用。
     */
    @Scheduled(fixedDelayString = "#{@workflowAppPoolProperties.reclaimInterval.toMillis()}")
    @Transactional(rollbackFor = Exception.class)
    public void reclaimStaleSlots() {
        OffsetDateTime staleThreshold = OffsetDateTime.now().minus(poolProperties.getMaxLeaseDuration());
        for (String mode : new String[]{WorkflowAppPool.APP_MODE_WORKFLOW, WorkflowAppPool.APP_MODE_ADVANCED_CHAT}) {
            int n = workflowAppPoolMapper.reclaimStaleBusySlots(mode, staleThreshold);
            if (n > 0) {
                log.info("定时回收僵死槽位 app_mode={} reclaimed={}", mode, n);
                recordReclaimCounter(mode, n);
            }
        }
        refreshPoolSizeCache();
    }

    /** 定时刷新池规模缓存，供 Prometheus 等抓取 gauge */
    @Scheduled(fixedDelay = 10000)
    public void refreshPoolSizeCacheScheduled() {
        refreshPoolSizeCache();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void release(String appId) {
        if (appId == null || appId.isBlank()) {
            return;
        }
        LambdaUpdateWrapper<WorkflowAppPool> update = new LambdaUpdateWrapper<WorkflowAppPool>()
                .eq(WorkflowAppPool::getAppId, appId)
                .set(WorkflowAppPool::getStatus, WorkflowAppPool.STATUS_IDLE)
                .set(WorkflowAppPool::getLockedAt, null)
                .set(WorkflowAppPool::getLockedByUserId, null);
        workflowAppPoolMapper.update(null, update);
        log.debug("池释放 app_id={}", appId);
        refreshPoolSizeCache();
    }

    @Override
    public List<PoolStats> getPoolStats(String appMode, boolean includeSlots) {
        String[] modes = (appMode != null && !appMode.isBlank())
                ? new String[]{appMode}
                : new String[]{WorkflowAppPool.APP_MODE_WORKFLOW, WorkflowAppPool.APP_MODE_ADVANCED_CHAT};
        List<PoolStats> result = new ArrayList<>();
        for (String mode : modes) {
            int idle = workflowAppPoolMapper.countByModeAndStatus(mode, WorkflowAppPool.STATUS_IDLE);
            int busy = workflowAppPoolMapper.countByModeAndStatus(mode, WorkflowAppPool.STATUS_BUSY);
            List<PoolSlotDTO> slots = null;
            if (includeSlots) {
                List<WorkflowAppPool> list = workflowAppPoolMapper.selectList(
                        new LambdaQueryWrapper<WorkflowAppPool>().eq(WorkflowAppPool::getAppMode, mode));
                slots = list.stream().map(this::toSlotDTO).collect(Collectors.toList());
            }
            result.add(PoolStats.builder()
                    .appMode(mode)
                    .idleCount(idle)
                    .busyCount(busy)
                    .slots(slots)
                    .build());
        }
        return result;
    }

    private PoolSlotDTO toSlotDTO(WorkflowAppPool e) {
        return PoolSlotDTO.builder()
                .appId(e.getAppId())
                .appMode(e.getAppMode())
                .status(e.getStatus())
                .lockedAt(e.getLockedAt())
                .lockedByUserId(e.getLockedByUserId())
                .build();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int reclaimStaleByMode(String appMode) {
        String mode = (appMode != null && !appMode.isBlank()) ? appMode : WorkflowAppPool.APP_MODE_WORKFLOW;
        OffsetDateTime staleThreshold = OffsetDateTime.now().minus(poolProperties.getMaxLeaseDuration());
        int n = workflowAppPoolMapper.reclaimStaleBusySlots(mode, staleThreshold);
        if (n > 0) {
            log.info("手动回收僵死槽位 app_mode={} reclaimed={}", mode, n);
            recordReclaimCounter(mode, n);
            refreshPoolSizeCache();
        }
        return n;
    }
}
