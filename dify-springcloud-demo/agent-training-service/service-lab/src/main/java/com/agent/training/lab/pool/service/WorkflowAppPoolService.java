package com.agent.training.lab.pool.service;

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
     * 将 App 释放回池（幂等：若已是 idle 也视为成功）。
     * @param appId Dify App ID
     */
    void release(String appId);
}
