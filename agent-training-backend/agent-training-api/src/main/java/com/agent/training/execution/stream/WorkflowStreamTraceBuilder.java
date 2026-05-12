package com.agent.training.execution.stream;

import com.agent.training.common.workflow.stream.WorkflowStreamAuditContext;
import com.agent.training.execution.dto.ExecutionTraceDTO;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;
import java.util.UUID;

/**
 * 从 {@link WorkflowStreamAuditContext} 构建 {@link ExecutionTraceDTO}，用于异步落库。
 * 标准演练与自由实验共用，通过参数区分 executionMode、workflowId。
 */
public final class WorkflowStreamTraceBuilder {

    private static final Logger log = LoggerFactory.getLogger(WorkflowStreamTraceBuilder.class);

    private WorkflowStreamTraceBuilder() {
    }

    /**
     * 构建审计记录 DTO。caller 负责调用 executionClient.saveTrace 落库。
     *
     * @param ctx            流式运行期间填充的审计上下文
     * @param userId         用户 ID
     * @param taskId         任务 ID
     * @param inputs         运行输入（可为 null，会序列化为 trace.inputs）
     * @param executionMode  STANDARD 或 EXPERIMENT
     * @param workflowId     自由实验时传，否则 null
     * @param objectMapper   用于序列化 inputs/outputs/parsedLogs
     * @param conversationId 聊天工作流会话 ID（可选，用于运行记录按会话合并）
     * @return 已填充 id、基础字段与 parsedLogs 的 DTO
     */
    public static ExecutionTraceDTO buildTrace(
            WorkflowStreamAuditContext ctx,
            UUID userId,
            UUID taskId,
            Object inputs,
            String executionMode,
            UUID workflowId,
            ObjectMapper objectMapper,
            String conversationId) {
        long duration = System.currentTimeMillis() - ctx.getStartTimeMs();
        ExecutionTraceDTO trace = new ExecutionTraceDTO();
        trace.setId(UUID.randomUUID());
        trace.setUserId(userId);
        trace.setTaskId(taskId);
        trace.setWorkflowId(workflowId);
        trace.setRunId(ctx.getRunId().get());
        trace.setExecutionMode(executionMode);
        trace.setStatus(ctx.getStatus().get());
        trace.setDurationMs(duration);
        try {
            if (inputs != null) trace.setInputs(objectMapper.valueToTree(inputs));
            Map<String, Object> out = ctx.getOutputs().get();
            if (out != null) {
                trace.setOutputs(objectMapper.valueToTree(out));
            } else {
                Map<String, String> simpleOutput = new HashMap<>();
                simpleOutput.put("text", ctx.getFullText().get().toString());
                trace.setOutputs(objectMapper.valueToTree(simpleOutput));
            }
            Map<String, Object> summary = ctx.getSummary().get();
            if (summary == null) {
                summary = new LinkedHashMap<>();
                summary.put("total_steps", 0);
                summary.put("total_tokens", 0);
                summary.put("workflow_status", ctx.getStatus().get());
                summary.put("workflow_error", null);
            }
            Map<String, Object> parsedLogs = new LinkedHashMap<>();
            parsedLogs.put("steps", new ArrayList<>(ctx.getSteps()));
            parsedLogs.put("summary", summary);
            trace.setParsedLogs(objectMapper.valueToTree(parsedLogs));
        } catch (Exception e) {
            log.warn("构建执行轨迹 outputs/parsedLogs 失败: {}", e.getMessage());
        }
        if (conversationId != null && !conversationId.isBlank()) trace.setConversationId(conversationId);
        return trace;
    }
}
