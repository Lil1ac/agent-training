package com.agent.training.lab.pool.service;

import com.agent.training.lab.pool.dto.PoolStats;
import com.agent.training.lab.pool.dto.PoolAuditRecord;
import com.agent.training.lab.pool.dto.PoolQueueStats;

import java.util.List;
import java.util.UUID;

/**
 * 工作流 App 池：按类型（工作流 / 聊天工作流）分配与释放，供学生工作流执行时使用（虚拟多租户）。
 */
public interface WorkflowAppPoolService {

    /**
     * 从池中按类型分配一个空闲 App。
     * @param lockedByUserId 当前占用者（可选，便于排查）
     * @param appMode Dify App 模式：workflow（普通工作流）| advanced-chat（聊天工作流）
     * @return 分配到的 Dify App ID
     * @throws com.agent.training.common.exception.BusinessException 该类型池中无空闲 App 时抛出
     */
    String allocate(UUID lockedByUserId, String appMode);

    /**
     * 将 App 释放回池（仅占用者本人可释放，防止误释放）。
     * @param appId Dify App ID
     * @param lockedByUserId 当前用户
     */
    void release(String appId, UUID lockedByUserId);

    /**
     * 获取指定类型的池统计（含可选槽位列表）。
     * @param appMode workflow | advanced-chat，为 null 时返回所有类型
     * @param includeSlots 是否包含槽位列表
     * @return 各 app_mode 的统计；若 appMode 非空则仅返回该 mode 的单个元素列表
     */
    List<PoolStats> getPoolStats(String appMode, boolean includeSlots);

    /**
     * 按类型手动回收超时未释放的 busy 槽位（与定时回收逻辑一致）。
     * @param appMode workflow | advanced-chat
     * @return 回收的槽位数量
     */
    int reclaimStaleByMode(String appMode);

    /**
     * 管理员新增槽位（默认 idle）。
     */
    void addSlot(String appId, String appMode, UUID operatorUserId, String reason);

    /**
     * 批量创建 App 并添加到池（自动生成序号名称如 App-workflow-pool-1）。
     * @param count 数量
     * @param appMode Dify App 模式：workflow | advanced-chat
     * @param operatorUserId 操作人
     * @return 创建的 Dify App ID 列表
     */
    List<String> batchCreateAndAdd(int count, String appMode, UUID operatorUserId);

    /**
     * 批量删除 idle 槽位（按创建时间倒序，从最新创建的开始删）。
     * @param count 数量
     * @param appMode Dify App 模式：workflow | advanced-chat
     * @param operatorUserId 操作人
     * @return 删除的槽位数量
     */
    int batchRemove(int count, String appMode, UUID operatorUserId);

    /**
     * 管理员删除槽位（仅 idle 可删）。
     */
    void removeSlot(String appId, UUID operatorUserId, String reason);

    /**
     * 管理员强制释放槽位。
     */
    void forceRelease(String appId, UUID operatorUserId, String reason);

    /**
     * 获取排队统计信息。
     */
    List<PoolQueueStats> getQueueStats(String appMode);

    /**
     * 查询最近审计记录。
     */
    List<PoolAuditRecord> listRecentAudits(int limit);
}
