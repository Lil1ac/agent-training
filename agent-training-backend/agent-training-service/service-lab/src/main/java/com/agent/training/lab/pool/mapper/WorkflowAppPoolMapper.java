package com.agent.training.lab.pool.mapper;

import com.agent.training.lab.pool.entity.WorkflowAppPool;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Mapper
public interface WorkflowAppPoolMapper extends BaseMapper<WorkflowAppPool> {

    /**
     * 按类型原子分配一个空闲 App（UPDATE ... RETURNING，避免二次往返）。
     * @param appMode Dify App 模式：workflow | advanced-chat
     * @param lockedByUserId 当前占用用户
     * @return 分配到的 appId；无可分配时返回 null
     */
    String allocateOneReturning(@Param("appMode") String appMode, @Param("lockedByUserId") java.util.UUID lockedByUserId);

    /**
     * 将超时未释放的占用回收为空闲（僵死回收）。
     * @param appMode 池类型
     * @param olderThan 仅回收 locked_at 早于此时间的记录
     * @return 回收条数
     */
    int reclaimStaleBusySlots(@Param("appMode") String appMode, @Param("olderThan") OffsetDateTime olderThan);

    /**
     * 列出即将被僵死回收的 busy 槽位上的占用者（与 {@link #reclaimStaleBusySlots} 条件一致），用于同步清理 Redis 运行锁与运行登记。
     */
    List<UUID> listStaleBusyOccupantUserIds(@Param("appMode") String appMode, @Param("olderThan") OffsetDateTime olderThan);

    /**
     * 仅允许占用者本人释放槽位，避免误释放。
     */
    String releaseOwnedReturningMode(@Param("appId") String appId, @Param("lockedByUserId") java.util.UUID lockedByUserId);

    /**
     * 按类型与状态统计槽位数量（供指标与管理 API 使用）。
     * @param appMode Dify App 模式：workflow | advanced-chat
     * @param status idle | busy
     * @return 数量
     */
    int countByModeAndStatus(@Param("appMode") String appMode, @Param("status") String status);

    /**
     * 强制释放指定 appId（管理员操作，不校验占用者）。
     */
    int forceRelease(@Param("appId") String appId);

    /**
     * 仅允许删除 idle 槽位（逻辑删除）。
     */
    int removeIdleSlot(@Param("appId") String appId);

    /**
     * 查询指定 appId 的当前记录。
     */
    WorkflowAppPool selectByAppId(@Param("appId") String appId);

    /**
     * 按阈值统计僵死 busy 槽位数量。
     */
    int countStaleBusySlots(@Param("appMode") String appMode, @Param("olderThan") OffsetDateTime olderThan);

    /**
     * 按创建时间倒序删除 idle 槽位（从大到小删），用于批量删除。
     * @param appMode 池类型
     * @param limit 删除数量
     * @return 删除条数
     */
    int deleteIdleSlotsByModeOrdered(@Param("appMode") String appMode, @Param("limit") int limit);

    /**
     * 查询指定模式的所有槽位名称（用于计算序号）。
     */
    List<String> selectNamesByMode(@Param("appMode") String appMode);

    /**
     * 按创建时间倒序查询指定模式的 appId 列表（用于批量删除前获取待删除的 App ID）。
     */
    List<String> selectAppIdsByModeOrdered(@Param("appMode") String appMode, @Param("limit") int limit);
}
