package com.agent.training.lab.pool.mapper;

import com.agent.training.lab.pool.entity.WorkflowAppPool;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.OffsetDateTime;

@Mapper
public interface WorkflowAppPoolMapper extends BaseMapper<WorkflowAppPool> {

    /**
     * 按类型分配一个空闲 App（SELECT FOR UPDATE SKIP LOCKED，避免并发覆盖）
     * @param appMode Dify App 模式：workflow | advanced-chat
     * @return 被锁定的记录，若无可分配则返回 null
     */
    WorkflowAppPool selectOneIdleForUpdateSkipLocked(@Param("appMode") String appMode);

    /**
     * 将超时未释放的占用回收为空闲（僵死回收）。
     * @param appMode 池类型
     * @param olderThan 仅回收 locked_at 早于此时间的记录
     * @return 回收条数
     */
    int reclaimStaleBusySlots(@Param("appMode") String appMode, @Param("olderThan") OffsetDateTime olderThan);

    /**
     * 按类型与状态统计槽位数量（供指标与管理 API 使用）。
     * @param appMode Dify App 模式：workflow | advanced-chat
     * @param status idle | busy
     * @return 数量
     */
    int countByModeAndStatus(@Param("appMode") String appMode, @Param("status") String status);
}
