package com.agent.training.lab.pool.service.impl;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.lab.pool.config.WorkflowAppPoolProperties;
import com.agent.training.lab.pool.entity.WorkflowAppPool;
import com.agent.training.lab.pool.mapper.WorkflowAppPoolMapper;
import com.agent.training.lab.pool.service.WorkflowAppPoolService;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.UUID;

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

    private final WorkflowAppPoolMapper workflowAppPoolMapper;
    private final WorkflowAppPoolProperties poolProperties;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String allocate(UUID lockedByUserId, String appMode) {
        String mode = (appMode != null && !appMode.isBlank()) ? appMode : WorkflowAppPool.APP_MODE_WORKFLOW;
        WorkflowAppPool row = tryAllocateOne(mode);
        if (row == null && poolProperties.isReclaimOnAllocate()) {
            OffsetDateTime staleThreshold = OffsetDateTime.now().minus(poolProperties.getMaxLeaseDuration());
            int reclaimed = workflowAppPoolMapper.reclaimStaleBusySlots(mode, staleThreshold);
            if (reclaimed > 0) {
                log.info("池分配前回收僵死槽位 app_mode={} reclaimed={}", mode, reclaimed);
            }
            row = tryAllocateOne(mode);
        }
        if (row == null) {
            throw new BusinessException("workflow_pool_exhausted", "工作流 App 池（" + mode + "）暂无空闲，请稍后重试");
        }
        LambdaUpdateWrapper<WorkflowAppPool> update = new LambdaUpdateWrapper<WorkflowAppPool>()
                .eq(WorkflowAppPool::getId, row.getId())
                .set(WorkflowAppPool::getStatus, WorkflowAppPool.STATUS_BUSY)
                .set(WorkflowAppPool::getLockedAt, OffsetDateTime.now())
                .set(WorkflowAppPool::getLockedByUserId, lockedByUserId);
        workflowAppPoolMapper.update(null, update);
        log.debug("池分配 app_id={} app_mode={} lockedBy={}", row.getAppId(), mode, lockedByUserId);
        return row.getAppId();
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
            }
        }
    }

    @Override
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
    }
}
