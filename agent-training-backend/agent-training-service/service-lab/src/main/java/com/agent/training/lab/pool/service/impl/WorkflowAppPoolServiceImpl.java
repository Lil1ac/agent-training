package com.agent.training.lab.pool.service.impl;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.exception.PoolErrorCodes;
import com.agent.training.lab.common.lock.WorkflowRunLockManager;
import com.agent.training.lab.common.timeout.RunningWorkflowRegistry;
import com.agent.training.lab.pool.config.WorkflowAppPoolProperties;
import com.agent.training.lab.pool.dto.PoolSlotDTO;
import com.agent.training.lab.pool.dto.PoolStats;
import com.agent.training.lab.pool.dto.PoolAuditRecord;
import com.agent.training.lab.pool.dto.PoolQueueStats;
import com.agent.training.lab.pool.entity.WorkflowAppPool;
import com.agent.training.lab.pool.mapper.WorkflowAppPoolAuditMapper;
import com.agent.training.lab.pool.mapper.WorkflowAppPoolMapper;
import com.agent.training.lab.pool.service.AppPoolQueueNotifyService;
import com.agent.training.lab.pool.service.AppPoolWaitQueueService;
import com.agent.training.lab.pool.service.WorkflowAppPoolService;
import com.agent.training.lab.pool.event.PoolAuditEvent;
import com.dify.infra.console.client.DifyAppClient;
import com.dify.infra.console.model.DifyApp;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import jakarta.annotation.PostConstruct;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

/**
 * 工作流 App 池实现：大厂级池化思路。
 * <ul>
 *   <li>租约超时：超过 maxLeaseDuration 的占用视为僵死，可被回收</li>
 *   <li>分配时回收：无空闲时先尝试回收僵死再重试</li>
 *   <li>定时回收：按 reclaimInterval 周期回收僵死槽位，避免长期占用不释放</li>
 *   <li>三源补偿：僵死回收 / 分配前回收 / 强制释放时，同步清理 Redis 运行登记与运行互斥锁，与 DB 池状态对齐</li>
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
    private static final String ACTION_ADD = "add";
    private static final String ACTION_REMOVE = "remove";
    private static final String ACTION_FORCE_RELEASE = "force_release";
    private static final String ACTION_RECLAIM = "reclaim";
    private static final String[] ALL_MODES = new String[]{WorkflowAppPool.APP_MODE_WORKFLOW, WorkflowAppPool.APP_MODE_ADVANCED_CHAT};

    private final WorkflowAppPoolMapper workflowAppPoolMapper;
    private final WorkflowAppPoolAuditMapper workflowAppPoolAuditMapper;
    private final WorkflowAppPoolProperties poolProperties;
    private final MeterRegistry meterRegistry;
    private final AppPoolWaitQueueService appPoolWaitQueueService;
    private final AppPoolQueueNotifyService appPoolQueueNotifyService;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final RunningWorkflowRegistry runningWorkflowRegistry;
    private final WorkflowRunLockManager workflowRunLockManager;
    private final DifyAppClient difyAppClient;

    // 缓存各 mode 的 idle/busy 数量，供 gauge 使用，由定时任务刷新
    private final AtomicInteger cachedIdleWorkflow = new AtomicInteger(0);
    private final AtomicInteger cachedBusyWorkflow = new AtomicInteger(0);
    private final AtomicInteger cachedIdleAdvancedChat = new AtomicInteger(0);
    private final AtomicInteger cachedBusyAdvancedChat = new AtomicInteger(0);
    private final AtomicInteger cachedQueueWorkflow = new AtomicInteger(0);
    private final AtomicInteger cachedQueueAdvancedChat = new AtomicInteger(0);
    private final AtomicInteger cachedStaleWorkflow = new AtomicInteger(0);
    private final AtomicInteger cachedStaleAdvancedChat = new AtomicInteger(0);
    private final Map<String, Timer> allocateTimersByMode = new HashMap<>();
    private final Map<String, Counter> allocateSuccessCountersByMode = new HashMap<>();
    private final Map<String, Counter> allocateExhaustedCountersByMode = new HashMap<>();
    private final Map<String, Counter> allocateOtherFailCountersByMode = new HashMap<>();
    private final Map<String, Counter> reclaimCountersByMode = new HashMap<>();
    private final Map<String, Counter> forceReleaseCountersByMode = new HashMap<>();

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
        Gauge.builder(METRIC_POOL + ".queue.size", cachedQueueWorkflow, AtomicInteger::get)
                .tag(TAG_APP_MODE, WorkflowAppPool.APP_MODE_WORKFLOW)
                .register(meterRegistry);
        Gauge.builder(METRIC_POOL + ".queue.size", cachedQueueAdvancedChat, AtomicInteger::get)
                .tag(TAG_APP_MODE, WorkflowAppPool.APP_MODE_ADVANCED_CHAT)
                .register(meterRegistry);
        Gauge.builder(METRIC_POOL + ".stale.count", cachedStaleWorkflow, AtomicInteger::get)
                .tag(TAG_APP_MODE, WorkflowAppPool.APP_MODE_WORKFLOW)
                .register(meterRegistry);
        Gauge.builder(METRIC_POOL + ".stale.count", cachedStaleAdvancedChat, AtomicInteger::get)
                .tag(TAG_APP_MODE, WorkflowAppPool.APP_MODE_ADVANCED_CHAT)
                .register(meterRegistry);
        preRegisterMeters();
        refreshPoolSizeCache();
        refreshDerivedMetricsCache();
    }

    private void preRegisterMeters() {
        for (String mode : ALL_MODES) {
            allocateTimersByMode.put(mode, meterRegistry.timer(METRIC_POOL + ".allocate.duration", TAG_APP_MODE, mode));
            allocateSuccessCountersByMode.put(mode, meterRegistry.counter(METRIC_POOL + ".allocate.total", TAG_APP_MODE, mode, TAG_RESULT, "success"));
            allocateExhaustedCountersByMode.put(mode, meterRegistry.counter(METRIC_POOL + ".allocate.total", TAG_APP_MODE, mode, TAG_RESULT, "failure_exhausted"));
            allocateOtherFailCountersByMode.put(mode, meterRegistry.counter(METRIC_POOL + ".allocate.total", TAG_APP_MODE, mode, TAG_RESULT, "failure_other"));
            reclaimCountersByMode.put(mode, meterRegistry.counter(METRIC_POOL + ".reclaim.total", TAG_APP_MODE, mode));
            forceReleaseCountersByMode.put(mode, meterRegistry.counter(METRIC_POOL + ".force_release.total", TAG_APP_MODE, mode, TAG_RESULT, "success"));
        }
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
            sample.stop(allocateTimersByMode.get(mode));
            allocateSuccessCountersByMode.get(mode).increment();
            return appId;
        } catch (BusinessException e) {
            sample.stop(allocateTimersByMode.get(mode));
            if (PoolErrorCodes.WORKFLOW_POOL_EXHAUSTED.equals(e.getErrorCode())) {
                allocateExhaustedCountersByMode.get(mode).increment();
            } else {
                allocateOtherFailCountersByMode.get(mode).increment();
            }
            throw e;
        } catch (Exception e) {
            sample.stop(allocateTimersByMode.get(mode));
            allocateOtherFailCountersByMode.get(mode).increment();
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
            String appId = tryAllocateOne(lockedByUserId, mode);
            if (appId == null && poolProperties.isReclaimOnAllocate()) {
                OffsetDateTime staleThreshold = OffsetDateTime.now().minus(poolProperties.getMaxLeaseDuration());
                List<UUID> staleOccupants = workflowAppPoolMapper.listStaleBusyOccupantUserIds(mode, staleThreshold);
                int reclaimed = workflowAppPoolMapper.reclaimStaleBusySlots(mode, staleThreshold);
                if (reclaimed > 0) {
                    reconcileRunningStateForUsers(staleOccupants);
                    log.info("池分配前回收僵死槽位 app_mode={} reclaimed={}", mode, reclaimed);
                    recordReclaimCounter(mode, reclaimed);
                }
                appId = tryAllocateOne(lockedByUserId, mode);
            }
            if (appId != null && !appId.isBlank()) {
                decrementIdleIncrementBusy(mode);
                log.debug("池分配 app_id={} app_mode={} lockedBy={}", appId, mode, lockedByUserId);
                return appId;
            }
            attempts++;
        }
        if (poolProperties.isQueueEnabled() && lockedByUserId != null) {
            int pos = appPoolWaitQueueService.enqueue(mode, lockedByUserId, poolProperties.getQueueTimeout());
            throw new BusinessException(PoolErrorCodes.APP_POOL_QUEUED, "执行环境繁忙，已进入队列（前方约 " + Math.max(pos, 1) + " 人），请等待自动通知");
        }
        throw new BusinessException(PoolErrorCodes.WORKFLOW_POOL_EXHAUSTED, "工作流 App 池（" + mode + "）暂无空闲，请稍后重试");
    }

    private void recordReclaimCounter(String mode, int reclaimed) {
        reclaimCountersByMode.get(mode).increment(reclaimed);
        if (WorkflowAppPool.APP_MODE_ADVANCED_CHAT.equals(mode)) {
            cachedBusyAdvancedChat.addAndGet(-reclaimed);
            cachedIdleAdvancedChat.addAndGet(reclaimed);
        } else {
            cachedBusyWorkflow.addAndGet(-reclaimed);
            cachedIdleWorkflow.addAndGet(reclaimed);
        }
    }

    private void refreshDerivedMetricsCache() {
        OffsetDateTime staleThreshold = OffsetDateTime.now().minus(poolProperties.getMaxLeaseDuration());
        cachedQueueWorkflow.set((int) appPoolWaitQueueService.getQueueSize(WorkflowAppPool.APP_MODE_WORKFLOW));
        cachedQueueAdvancedChat.set((int) appPoolWaitQueueService.getQueueSize(WorkflowAppPool.APP_MODE_ADVANCED_CHAT));
        cachedStaleWorkflow.set(workflowAppPoolMapper.countStaleBusySlots(WorkflowAppPool.APP_MODE_WORKFLOW, staleThreshold));
        cachedStaleAdvancedChat.set(workflowAppPoolMapper.countStaleBusySlots(WorkflowAppPool.APP_MODE_ADVANCED_CHAT, staleThreshold));
    }

    private String tryAllocateOne(UUID lockedByUserId, String mode) {
        return workflowAppPoolMapper.allocateOneReturning(mode, lockedByUserId);
    }

    private void decrementIdleIncrementBusy(String mode) {
        if (WorkflowAppPool.APP_MODE_ADVANCED_CHAT.equals(mode)) {
            cachedIdleAdvancedChat.decrementAndGet();
            cachedBusyAdvancedChat.incrementAndGet();
        } else {
            cachedIdleWorkflow.decrementAndGet();
            cachedBusyWorkflow.incrementAndGet();
        }
    }

    private void incrementIdleDecrementBusy(String mode) {
        if (WorkflowAppPool.APP_MODE_ADVANCED_CHAT.equals(mode)) {
            cachedIdleAdvancedChat.incrementAndGet();
            cachedBusyAdvancedChat.decrementAndGet();
        } else {
            cachedIdleWorkflow.incrementAndGet();
            cachedBusyWorkflow.decrementAndGet();
        }
    }

    /**
     * 定时回收超时未释放的占用，避免因异常/断连导致槽位永久占用。
     */
    @Scheduled(fixedDelayString = "#{@workflowAppPoolProperties.reclaimInterval.toMillis()}")
    @Transactional(rollbackFor = Exception.class)
    public void reclaimStaleSlots() {
        OffsetDateTime staleThreshold = OffsetDateTime.now().minus(poolProperties.getMaxLeaseDuration());
        for (String mode : ALL_MODES) {
            List<UUID> staleOccupants = workflowAppPoolMapper.listStaleBusyOccupantUserIds(mode, staleThreshold);
            int n = workflowAppPoolMapper.reclaimStaleBusySlots(mode, staleThreshold);
            if (n > 0) {
                reconcileRunningStateForUsers(staleOccupants);
                log.info("定时回收僵死槽位 app_mode={} reclaimed={}", mode, n);
                recordReclaimCounter(mode, n);
                applicationEventPublisher.publishEvent(new PoolAuditEvent(
                        null, mode, ACTION_RECLAIM, null, "scheduled reclaim",
                        WorkflowAppPool.STATUS_BUSY, WorkflowAppPool.STATUS_IDLE));
                notifyQueuedUsers(mode, n);
            }
        }
        refreshPoolSizeCache();
        refreshDerivedMetricsCache();
    }

    /** 定时刷新池规模缓存，供 Prometheus 等抓取 gauge */
    @Scheduled(fixedDelay = 10000)
    public void refreshPoolSizeCacheScheduled() {
        refreshPoolSizeCache();
        refreshDerivedMetricsCache();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void release(String appId, UUID lockedByUserId) {
        if (appId == null || appId.isBlank() || lockedByUserId == null) {
            return;
        }
        List<WorkflowAppPool> records = workflowAppPoolMapper.selectList(
                new LambdaQueryWrapper<WorkflowAppPool>().eq(WorkflowAppPool::getAppId, appId));
        int released = workflowAppPoolMapper.releaseOwned(appId, lockedByUserId);
        if (released > 0) {
            String mode = records.isEmpty() ? WorkflowAppPool.APP_MODE_WORKFLOW : records.get(0).getAppMode();
            incrementIdleDecrementBusy(mode);
            log.debug("池释放 app_id={} lockedBy={}", appId, lockedByUserId);
            notifyQueuedUsers(mode, 1);
        }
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
                .name(e.getName())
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
        List<UUID> staleOccupants = workflowAppPoolMapper.listStaleBusyOccupantUserIds(mode, staleThreshold);
        int n = workflowAppPoolMapper.reclaimStaleBusySlots(mode, staleThreshold);
        if (n > 0) {
            reconcileRunningStateForUsers(staleOccupants);
            log.info("手动回收僵死槽位 app_mode={} reclaimed={}", mode, n);
            recordReclaimCounter(mode, n);
            applicationEventPublisher.publishEvent(new PoolAuditEvent(
                    null, mode, ACTION_RECLAIM, null, "manual reclaim",
                    WorkflowAppPool.STATUS_BUSY, WorkflowAppPool.STATUS_IDLE));
            notifyQueuedUsers(mode, n);
        }
        refreshDerivedMetricsCache();
        return n;
    }

    private void notifyQueuedUsers(String appMode, int slots) {
        for (int i = 0; i < slots; i++) {
            UUID userId = appPoolWaitQueueService.pollNextValidUser(appMode);
            if (userId == null) {
                return;
            }
            appPoolQueueNotifyService.notifySlotAvailable(userId, appMode);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void addSlot(String appId, String appMode, UUID operatorUserId, String reason) {
        if (appId == null || appId.isBlank()) {
            throw new BusinessException(PoolErrorCodes.INVALID_PARAM, "appId 不能为空");
        }
        String mode = (appMode == null || appMode.isBlank()) ? WorkflowAppPool.APP_MODE_WORKFLOW : appMode;
        WorkflowAppPool existing = workflowAppPoolMapper.selectByAppId(appId);
        if (existing != null) {
            throw new BusinessException(PoolErrorCodes.APP_POOL_SLOT_EXISTS, "槽位已存在");
        }
        WorkflowAppPool slot = new WorkflowAppPool();
        slot.setAppId(appId);
        slot.setAppMode(mode);
        slot.setStatus(WorkflowAppPool.STATUS_IDLE);
        workflowAppPoolMapper.insert(slot);
        if (WorkflowAppPool.APP_MODE_ADVANCED_CHAT.equals(mode)) {
            cachedIdleAdvancedChat.incrementAndGet();
        } else {
            cachedIdleWorkflow.incrementAndGet();
        }
        applicationEventPublisher.publishEvent(new PoolAuditEvent(
                appId, mode, ACTION_ADD, operatorUserId, reason, null, WorkflowAppPool.STATUS_IDLE));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public List<String> batchCreateAndAdd(int count, String appMode, UUID operatorUserId) {
        if (count <= 0) {
            throw new BusinessException(PoolErrorCodes.INVALID_PARAM, "数量必须大于 0");
        }
        String mode = (appMode == null || appMode.isBlank()) ? WorkflowAppPool.APP_MODE_WORKFLOW : appMode;

        // 查询当前最大序号
        int startSeq = 1;
        List<String> existingNames = workflowAppPoolMapper.selectNamesByMode(mode);
        if (existingNames != null && !existingNames.isEmpty()) {
            String prefix = "App-" + mode + "-pool-";
            for (String n : existingNames) {
                if (n != null && n.startsWith(prefix)) {
                    try {
                        int seq = Integer.parseInt(n.substring(prefix.length()));
                        if (seq >= startSeq) {
                            startSeq = seq + 1;
                        }
                    } catch (NumberFormatException ignored) {
                        // ignore
                    }
                }
            }
        }

        List<String> createdAppIds = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            String name = "App-" + mode + "-pool-" + (startSeq + i);
            DifyApp difyApp = new DifyApp();
            difyApp.setName(name);
            difyApp.setMode(mode);
            DifyApp created = difyAppClient.createApp(difyApp);
            String appId = created.getId();
            if (appId == null || appId.isBlank()) {
                throw new BusinessException(PoolErrorCodes.INVALID_PARAM, "Dify 创建 App 失败，未返回 App ID");
            }

            WorkflowAppPool existing = workflowAppPoolMapper.selectByAppId(appId);
            if (existing != null) {
                throw new BusinessException(PoolErrorCodes.APP_POOL_SLOT_EXISTS, "槽位已存在: " + appId);
            }
            WorkflowAppPool slot = new WorkflowAppPool();
            slot.setAppId(appId);
            slot.setName(name);
            slot.setAppMode(mode);
            slot.setStatus(WorkflowAppPool.STATUS_IDLE);
            workflowAppPoolMapper.insert(slot);
            createdAppIds.add(appId);

            if (WorkflowAppPool.APP_MODE_ADVANCED_CHAT.equals(mode)) {
                cachedIdleAdvancedChat.incrementAndGet();
            } else {
                cachedIdleWorkflow.incrementAndGet();
            }
            applicationEventPublisher.publishEvent(new PoolAuditEvent(
                    appId, mode, ACTION_ADD, operatorUserId, "batch create", null, WorkflowAppPool.STATUS_IDLE));
        }
        return createdAppIds;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int batchRemove(int count, String appMode, UUID operatorUserId) {
        if (count <= 0) {
            throw new BusinessException(PoolErrorCodes.INVALID_PARAM, "数量必须大于 0");
        }
        String mode = (appMode == null || appMode.isBlank()) ? WorkflowAppPool.APP_MODE_WORKFLOW : appMode;

        // 先查询要删除的 appId 列表
        List<String> appIdsToDelete = workflowAppPoolMapper.selectAppIdsByModeOrdered(mode, count);
        if (appIdsToDelete == null || appIdsToDelete.isEmpty()) {
            return 0;
        }

        // 先从 Dify 删除 App
        for (String appId : appIdsToDelete) {
            try {
                difyAppClient.deleteApp(appId);
                log.info("从 Dify 删除 App: {}", appId);
            } catch (Exception e) {
                log.warn("从 Dify 删除 App 失败: {}, 继续删除槽位记录", appId, e);
            }
        }

        int deleted = workflowAppPoolMapper.deleteIdleSlotsByModeOrdered(mode, count);
        if (WorkflowAppPool.APP_MODE_ADVANCED_CHAT.equals(mode)) {
            cachedIdleAdvancedChat.addAndGet(-deleted);
        } else {
            cachedIdleWorkflow.addAndGet(-deleted);
        }
        return deleted;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void removeSlot(String appId, UUID operatorUserId, String reason) {
        if (appId == null || appId.isBlank()) {
            throw new BusinessException(PoolErrorCodes.INVALID_PARAM, "appId 不能为空");
        }
        WorkflowAppPool existing = workflowAppPoolMapper.selectByAppId(appId);
        if (existing == null) {
            throw new BusinessException(PoolErrorCodes.APP_POOL_SLOT_NOT_FOUND, "槽位不存在");
        }
        if (!WorkflowAppPool.STATUS_IDLE.equals(existing.getStatus())) {
            throw new BusinessException(PoolErrorCodes.APP_POOL_SLOT_BUSY, "槽位忙碌，需先强制释放");
        }
        // 先从 Dify 删除 App
        try {
            difyAppClient.deleteApp(appId);
            log.info("从 Dify 删除 App: {}", appId);
        } catch (Exception e) {
            log.warn("从 Dify 删除 App 失败: {}, 继续删除槽位记录", appId, e);
        }
        int removed = workflowAppPoolMapper.removeIdleSlot(appId);
        if (removed <= 0) {
            throw new BusinessException(PoolErrorCodes.APP_POOL_SLOT_REMOVE_FAILED, "删除槽位失败");
        }
        if (WorkflowAppPool.APP_MODE_ADVANCED_CHAT.equals(existing.getAppMode())) {
            cachedIdleAdvancedChat.decrementAndGet();
        } else {
            cachedIdleWorkflow.decrementAndGet();
        }
        applicationEventPublisher.publishEvent(new PoolAuditEvent(
                appId, existing.getAppMode(), ACTION_REMOVE, operatorUserId, reason,
                WorkflowAppPool.STATUS_IDLE, null));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void forceRelease(String appId, UUID operatorUserId, String reason) {
        if (appId == null || appId.isBlank()) {
            throw new BusinessException(PoolErrorCodes.INVALID_PARAM, "appId 不能为空");
        }
        WorkflowAppPool existing = workflowAppPoolMapper.selectByAppId(appId);
        if (existing == null) {
            throw new BusinessException(PoolErrorCodes.APP_POOL_SLOT_NOT_FOUND, "槽位不存在");
        }
        if (!WorkflowAppPool.STATUS_BUSY.equals(existing.getStatus())) {
            return;
        }
        int n = workflowAppPoolMapper.forceRelease(appId);
        if (n > 0) {
            if (existing.getLockedByUserId() != null) {
                reconcileRunningStateForUsers(List.of(existing.getLockedByUserId()));
            }
            incrementIdleDecrementBusy(existing.getAppMode());
            forceReleaseCountersByMode.get(existing.getAppMode()).increment();
            notifyQueuedUsers(existing.getAppMode(), 1);
            applicationEventPublisher.publishEvent(new PoolAuditEvent(
                    appId, existing.getAppMode(), ACTION_FORCE_RELEASE, operatorUserId, reason,
                    WorkflowAppPool.STATUS_BUSY, WorkflowAppPool.STATUS_IDLE));
        }
    }

    @Override
    public List<PoolQueueStats> getQueueStats(String appMode) {
        String[] modes = (appMode != null && !appMode.isBlank()) ? new String[]{appMode} : ALL_MODES;
        List<PoolQueueStats> out = new ArrayList<>();
        for (String mode : modes) {
            out.add(PoolQueueStats.builder()
                    .appMode(mode)
                    .queueSize(appPoolWaitQueueService.getQueueSize(mode))
                    .droppedCount(appPoolWaitQueueService.getDroppedCount(mode))
                    .build());
        }
        return out;
    }

    @Override
    public List<PoolAuditRecord> listRecentAudits(int limit) {
        int max = Math.max(1, Math.min(limit, 200));
        return workflowAppPoolAuditMapper.listRecent(max);
    }

    /**
     * PostgreSQL 池已将槽位置 idle 后，清理 Redis 侧「运行登记 + 用户级运行互斥锁」，避免预检 / 互斥与 DB 长期不一致。
     */
    private void reconcileRunningStateForUsers(List<UUID> occupantUserIds) {
        if (occupantUserIds == null || occupantUserIds.isEmpty()) {
            return;
        }
        for (UUID userId : occupantUserIds) {
            if (userId == null) {
                continue;
            }
            runningWorkflowRegistry.unregister(userId);
            workflowRunLockManager.forceClearRunLockForUser(userId);
        }
    }
}
