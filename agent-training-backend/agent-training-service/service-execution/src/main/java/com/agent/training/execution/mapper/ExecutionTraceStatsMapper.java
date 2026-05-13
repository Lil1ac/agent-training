package com.agent.training.execution.mapper;

import com.agent.training.execution.dto.BadCaseStatItem;
import com.agent.training.execution.dto.DailyStatItem;
import com.agent.training.execution.dto.StatsByModeResponse;
import com.agent.training.execution.dto.StudentTaskSummaryItem;
import com.agent.training.execution.dto.TaskStatsAggregateDTO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.UUID;
import java.time.OffsetDateTime;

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
            """)
    TaskStatsAggregateDTO aggregateGlobal();

    @Select("""
            <script>
            SELECT TO_CHAR(created_at AT TIME ZONE #{zoneId}, 'YYYY-MM-DD') AS date,
                   COUNT(*)                                                 AS count,
                   COUNT(*) FILTER (WHERE status = 'SUCCEEDED')             AS succeeded,
                   COUNT(*) FILTER (WHERE status = 'FAILED')                AS failed,
                   COUNT(*) FILTER (WHERE status = 'STOPPED')               AS stopped
            FROM execution_trace
            WHERE deleted = 0
              AND created_at &gt;= #{from}
              AND created_at &lt; #{to}
              <if test='userId != null'>AND user_id = #{userId}</if>
              <if test='taskId != null'>AND task_id = #{taskId}</if>
            GROUP BY date
            ORDER BY date ASC
            </script>
            """)
    List<DailyStatItem> aggregateDaily(@Param("userId") UUID userId,
                                       @Param("taskId") UUID taskId,
                                       @Param("from") OffsetDateTime from,
                                       @Param("to") OffsetDateTime to,
                                       @Param("zoneId") String zoneId);

    @Select("""
            <script>
            SELECT COUNT(*) FILTER (WHERE execution_mode = 'STANDARD')   AS standard,
                   COUNT(*) FILTER (WHERE execution_mode = 'EXPERIMENT') AS experiment
            FROM execution_trace
            WHERE deleted = 0
              <if test='taskId != null'>AND task_id = #{taskId}</if>
              <if test='userId != null'>AND user_id = #{userId}</if>
            </script>
            """)
    StatsByModeResponse countByMode(@Param("taskId") UUID taskId, @Param("userId") UUID userId);

    @Select("""
            <script>
            SELECT bad_case_tag AS tag,
                   COUNT(*)     AS count
            FROM execution_trace
            WHERE deleted = 0
              AND user_id = #{userId}
              AND bad_case_tag IS NOT NULL
              AND bad_case_tag &lt;&gt; ''
              <if test='taskId != null'>AND task_id = #{taskId}</if>
            GROUP BY bad_case_tag
            </script>
            """)
    List<BadCaseStatItem> countBadCasesByUser(@Param("userId") UUID userId, @Param("taskId") UUID taskId);

    @Select("""
            <script>
            SELECT user_id AS userId,
                   task_id AS taskId,
                   COUNT(*) AS runCount,
                   COUNT(*) FILTER (WHERE status = 'SUCCEEDED') AS succeededCount,
                   COUNT(*) FILTER (WHERE status = 'FAILED') AS failedCount,
                   COUNT(*) FILTER (WHERE status = 'STOPPED') AS stoppedCount,
                   (ARRAY_AGG(status ORDER BY created_at DESC))[1] AS lastRunStatus,
                   MAX(created_at) AS lastRunAt
            FROM execution_trace
            WHERE deleted = 0
              AND user_id IS NOT NULL
              AND task_id IS NOT NULL
              <if test='taskId != null'>AND task_id = #{taskId}</if>
            GROUP BY user_id, task_id
            ORDER BY lastRunAt DESC
            </script>
            """)
    List<StudentTaskSummaryItem> summarizeStudentTasks(@Param("taskId") UUID taskId);
}
