package com.agent.training.execution.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.agent.training.execution.dto.ExecutionTraceListDTO;
import com.agent.training.execution.entity.ExecutionTrace;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.UUID;

/**
 * 执行跟踪Mapper接口
 */
@Mapper
public interface ExecutionTraceMapper extends BaseMapper<ExecutionTrace> {

    @Insert("""
            INSERT INTO execution_trace (id, user_id, task_id, task_version_id, workflow_id, run_id, execution_mode, status,
                inputs, outputs, parsed_logs, duration_ms, conversation_id, created_at, updated_at)
            VALUES (#{id}, #{userId}, #{taskId}, #{taskVersionId}, #{workflowId}, #{runId}, #{executionMode}, #{status},
                #{inputs,typeHandler=com.agent.training.common.handler.JacksonTypeHandler},
                #{outputs,typeHandler=com.agent.training.common.handler.JacksonTypeHandler},
                #{parsedLogs,typeHandler=com.agent.training.common.handler.JacksonTypeHandler},
                #{durationMs}, #{conversationId}, #{createdAt}, #{updatedAt})
            ON CONFLICT (id) DO NOTHING
            """)
    int insertIfAbsent(ExecutionTrace trace);

    @Select("""
            SELECT id, user_id, task_id, task_version_id, workflow_id, run_id, execution_mode
              FROM execution_trace WHERE id = #{id}
            """)
    ExecutionTrace selectTraceIdentity(@Param("id") UUID id);

    // 先对 ID 分页，只有命中当前页的轨迹才读取 JSONB 并计算预览。
    // C 区域设置下 [:print:] 不能识别中文。只移除非空白控制字符，保留学生的多语言输入和回答。
    @Select("""
            <script>
            WITH trace_page AS MATERIALIZED (
                SELECT id FROM execution_trace
                WHERE deleted = 0
                  <if test='keyword != null and keyword != ""'>
                    AND (run_id ILIKE CONCAT('%', #{keyword}, '%')
                         OR inputs->>'text' ILIKE CONCAT('%', #{keyword}, '%'))
                  </if>
                  <if test='userId != null'>AND user_id = #{userId}</if>
                  <if test='taskId != null'>AND task_id = #{taskId}</if>
                  <if test='status != null and status != ""'>AND status = #{status}</if>
                  <if test='executionMode != null and (executionMode == "STANDARD" or executionMode == "EXPERIMENT")'>AND execution_mode = #{executionMode}</if>
                ORDER BY created_at DESC, id DESC
                LIMIT #{limit} OFFSET #{offset}
            )
            SELECT id, user_id, task_id, task_version_id, workflow_id, run_id, execution_mode, status, duration_ms,
                   conversation_id, created_at, updated_at,
                   LEFT(run_id, 8) AS runIdShort,
                   COALESCE(
                     NULLIF(REGEXP_REPLACE(COALESCE(inputs->>'text', ''), '(?![[:space:]])[[:cntrl:]]', '', 'g'), ''),
                     COALESCE(inputs->>'query', '')
                   ) AS inputPreview,
                   COALESCE(
                     NULLIF(REGEXP_REPLACE(COALESCE(outputs->>'text', ''), '(?![[:space:]])[[:cntrl:]]', '', 'g'), ''),
                     NULLIF(REGEXP_REPLACE(COALESCE(outputs->>'answer', ''), '(?![[:space:]])[[:cntrl:]]', '', 'g'), ''),
                     NULLIF(REGEXP_REPLACE(COALESCE(outputs->>'result', ''), '(?![[:space:]])[[:cntrl:]]', '', 'g'), ''),
                     NULLIF(REGEXP_REPLACE(COALESCE(outputs->>'output', ''), '(?![[:space:]])[[:cntrl:]]', '', 'g'), ''),
                     ''
                   ) AS outputPreview,
                   (parsed_logs #>> '{summary,total_tokens}')::bigint AS totalTokens
            FROM execution_trace JOIN trace_page USING (id)
            ORDER BY created_at DESC, id DESC
            </script>
            """)
    List<ExecutionTraceListDTO> searchTraces(
            @Param("userId") java.util.UUID userId,
            @Param("taskId") java.util.UUID taskId,
            @Param("status") String status,
            @Param("keyword") String keyword,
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
            </script>
            """)
    long countTraces(
            @Param("userId") java.util.UUID userId,
            @Param("taskId") java.util.UUID taskId,
            @Param("status") String status,
            @Param("keyword") String keyword,
            @Param("executionMode") String executionMode);
}
