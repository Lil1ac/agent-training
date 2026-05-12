package com.agent.training.execution.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.agent.training.execution.dto.ExecutionTraceListDTO;
import com.agent.training.execution.entity.ExecutionTrace;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 执行跟踪Mapper接口
 */
@Mapper
public interface ExecutionTraceMapper extends BaseMapper<ExecutionTrace> {

    @Select("""
            <script>
            SELECT id, user_id, task_id, workflow_id, run_id, execution_mode, status, duration_ms,
                   feedback, bad_case_tag, comparison_group_id, conversation_id, created_at, updated_at,
                   LEFT(run_id, 8) AS runIdShort,
                   COALESCE(
                     NULLIF(REGEXP_REPLACE(COALESCE(inputs->>'text', ''), '[^[:print:][:space:]]', '', 'g'), ''),
                     COALESCE(inputs->>'query', '')
                   ) AS inputPreview,
                   COALESCE(
                     NULLIF(REGEXP_REPLACE(COALESCE(outputs->>'text', ''), '[^[:print:][:space:]]', '', 'g'), ''),
                     NULLIF(REGEXP_REPLACE(COALESCE(outputs->>'answer', ''), '[^[:print:][:space:]]', '', 'g'), ''),
                     NULLIF(REGEXP_REPLACE(COALESCE(outputs->>'result', ''), '[^[:print:][:space:]]', '', 'g'), ''),
                     NULLIF(REGEXP_REPLACE(COALESCE(outputs->>'output', ''), '[^[:print:][:space:]]', '', 'g'), ''),
                     ''
                   ) AS outputPreview,
                   (parsed_logs #>> '{summary,total_tokens}')::bigint AS totalTokens
            FROM execution_trace
            WHERE deleted = 0
              <if test='keyword != null and keyword != ""'>
                AND (run_id ILIKE CONCAT('%', #{keyword}, '%')
                     OR inputs->>'text' ILIKE CONCAT('%', #{keyword}, '%'))
              </if>
              <if test='userId != null'>AND user_id = #{userId}</if>
              <if test='taskId != null'>AND task_id = #{taskId}</if>
              <if test='status != null and status != ""'>AND status = #{status}</if>
              <if test='executionMode != null and (executionMode == "STANDARD" or executionMode == "EXPERIMENT")'>AND execution_mode = #{executionMode}</if>
              <if test='feedback != null and (feedback == "satisfied" or feedback == "unsatisfied")'>AND feedback = #{feedback}</if>
            ORDER BY created_at DESC
            LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<ExecutionTraceListDTO> searchTraces(
            @Param("userId") java.util.UUID userId,
            @Param("taskId") java.util.UUID taskId,
            @Param("status") String status,
            @Param("keyword") String keyword,
            @Param("feedback") String feedback,
            @Param("executionMode") String executionMode,
            @Param("limit") int limit,
            @Param("offset") int offset);

    @Select("""
            <script>
            SELECT COUNT(*) FROM execution_trace
            WHERE deleted = 0
              <if test='keyword != null and keyword != ""'>
                AND (run_id ILIKE CONCAT('%', #{keyword}, '%')
                     OR inputs->>'text' ILIKE CONCAT('%', #{keyword}, '%'))
              </if>
              <if test='userId != null'>AND user_id = #{userId}</if>
              <if test='taskId != null'>AND task_id = #{taskId}</if>
              <if test='status != null and status != ""'>AND status = #{status}</if>
              <if test='executionMode != null and (executionMode == "STANDARD" or executionMode == "EXPERIMENT")'>AND execution_mode = #{executionMode}</if>
              <if test='feedback != null and (feedback == "satisfied" or feedback == "unsatisfied")'>AND feedback = #{feedback}</if>
            </script>
            """)
    long countTraces(
            @Param("userId") java.util.UUID userId,
            @Param("taskId") java.util.UUID taskId,
            @Param("status") String status,
            @Param("keyword") String keyword,
            @Param("feedback") String feedback,
            @Param("executionMode") String executionMode);
}
