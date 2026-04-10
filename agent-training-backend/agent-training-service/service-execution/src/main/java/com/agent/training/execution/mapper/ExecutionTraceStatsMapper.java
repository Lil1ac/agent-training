package com.agent.training.execution.mapper;

import com.agent.training.execution.dto.TaskStatsAggregateDTO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.UUID;

/**
 * execution_trace 表的统计聚合查询 mapper。
 * 独立于 ExecutionTraceMapper，避免 BaseMapper 的 JacksonTypeHandler 影响聚合结果。
 * 使用显式 DTO 接收结果，避免 Map<String,Object> 被 JacksonTypeHandler 全局注册干扰。
 */
@Mapper
public interface ExecutionTraceStatsMapper {

    /**
     * 按 userId + taskId 列表批量聚合统计（SQL 层聚合，无内存加载）。
     * userId 为 null 时不限制用户（查所有用户的汇总）。
     */
    @Select("""
            SELECT task_id::text                                       AS taskId,
                   COUNT(*)                                           AS totalCount,
                   COUNT(*) FILTER (WHERE status = 'SUCCEEDED')      AS succeededCount,
                   COUNT(*) FILTER (WHERE status = 'FAILED')        AS failedCount,
                   COUNT(*) FILTER (WHERE status = 'STOPPED')        AS stoppedCount,
                   COUNT(*) FILTER (WHERE created_at >= CURRENT_DATE) AS todayCount,
                   AVG(duration_ms)                                   AS avgDurationMs,
                   AVG(NULLIF((parsed_logs #>> '{summary,total_tokens}')::numeric, 0)) AS avgTokens,
                   COUNT(*) FILTER (WHERE feedback = 'satisfied')     AS satisfiedCount
            FROM execution_trace
            WHERE deleted = 0
              AND user_id = #{userId}
              AND task_id = ANY(#{taskIds})
            GROUP BY task_id
            """)
    List<TaskStatsAggregateDTO> aggregateByUserAndTaskIds(@Param("userId") UUID userId,
                                                            @Param("taskIds") UUID[] taskIds);

    @Select("""
            SELECT task_id::text                                       AS taskId,
                   COUNT(*)                                           AS totalCount,
                   COUNT(*) FILTER (WHERE status = 'SUCCEEDED')      AS succeededCount,
                   COUNT(*) FILTER (WHERE status = 'FAILED')        AS failedCount,
                   COUNT(*) FILTER (WHERE status = 'STOPPED')        AS stoppedCount,
                   COUNT(*) FILTER (WHERE created_at >= CURRENT_DATE) AS todayCount,
                   AVG(duration_ms)                                   AS avgDurationMs,
                   AVG(NULLIF((parsed_logs #>> '{summary,total_tokens}')::numeric, 0)) AS avgTokens,
                   COUNT(*) FILTER (WHERE feedback = 'satisfied')     AS satisfiedCount
            FROM execution_trace
            WHERE deleted = 0
              AND task_id = ANY(#{taskIds})
            GROUP BY task_id
            """)
    List<TaskStatsAggregateDTO> aggregateByTaskIds(@Param("taskIds") UUID[] taskIds);

    /**
     * 全局统计（按 userId）
     */
    @Select("""
            SELECT COUNT(*)                                           AS totalCount,
                   COUNT(*) FILTER (WHERE status = 'SUCCEEDED')      AS succeededCount,
                   COUNT(*) FILTER (WHERE status = 'FAILED')        AS failedCount,
                   COUNT(*) FILTER (WHERE status = 'STOPPED')        AS stoppedCount,
                   COUNT(*) FILTER (WHERE created_at >= CURRENT_DATE) AS todayCount,
                   AVG(duration_ms)                                   AS avgDurationMs,
                   AVG(NULLIF((parsed_logs #>> '{summary,total_tokens}')::numeric, 0)) AS avgTokens,
                   COUNT(*) FILTER (WHERE feedback = 'satisfied')     AS satisfiedCount
            FROM execution_trace
            WHERE deleted = 0
              AND user_id = #{userId}
            """)
    TaskStatsAggregateDTO aggregateByUser(@Param("userId") UUID userId);

    /**
     * 全局统计（不限用户）
     */
    @Select("""
            SELECT 0                                                 AS totalCount,
                   COUNT(*) FILTER (WHERE status = 'SUCCEEDED')      AS succeededCount,
                   COUNT(*) FILTER (WHERE status = 'FAILED')        AS failedCount,
                   COUNT(*) FILTER (WHERE status = 'STOPPED')        AS stoppedCount,
                   COUNT(*) FILTER (WHERE created_at >= CURRENT_DATE) AS todayCount,
                   AVG(duration_ms)                                   AS avgDurationMs,
                   AVG(NULLIF((parsed_logs #>> '{summary,total_tokens}')::numeric, 0)) AS avgTokens,
                   COUNT(*) FILTER (WHERE feedback = 'satisfied')     AS satisfiedCount
            FROM execution_trace
            WHERE deleted = 0
            """)
    TaskStatsAggregateDTO aggregateGlobal();
}
