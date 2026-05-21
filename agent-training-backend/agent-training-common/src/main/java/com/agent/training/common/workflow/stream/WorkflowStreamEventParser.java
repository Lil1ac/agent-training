package com.agent.training.common.workflow.stream;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.LinkedHashMap;
import java.util.Map;

import static com.agent.training.common.workflow.stream.StreamEventType.*;

/**
 * 解析 Dify 工作流 SSE 事件，填充 {@link WorkflowStreamAuditContext}。
 * 标准演练与自由实验共用。
 */
public class WorkflowStreamEventParser {

    private static final Logger log = LoggerFactory.getLogger(WorkflowStreamEventParser.class);

    private final ObjectMapper objectMapper;

    public WorkflowStreamEventParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * 根据事件类型解析 data 并更新上下文。
     */
    public void parseEvent(String eventType, JsonNode data, WorkflowStreamAuditContext ctx) {
        if (PING.equals(eventType != null ? eventType : "")) return;
        if (data == null || !data.isObject()) return;
        String cid = getText(data, "conversation_id");
        if (cid != null && !cid.isBlank()) ctx.getConversationId().set(cid);
        long at = getLong(data, "created_at", System.currentTimeMillis() / 1000);
        try {
            switch (eventType != null ? eventType : "") {
                case WORKFLOW_STARTED    -> onWorkflowStarted(data, ctx);
                case NODE_STARTED        -> onNodeStarted(data, at, ctx);
                case NODE_FINISHED       -> onNodeFinished(data, at, ctx);
                case LOOP_STARTED        -> onCompositeStarted(data, at, ctx, LOOP_STARTED, NODE_TYPE_LOOP);
                case LOOP_NEXT           -> { /* 不写入 steps，避免覆盖卡片状态 */ }
                case LOOP_COMPLETED      -> onCompositeCompleted(data, at, ctx, NODE_TYPE_LOOP);
                case ITERATION_STARTED   -> onCompositeStarted(data, at, ctx, ITERATION_STARTED, NODE_TYPE_ITERATION);
                case ITERATION_NEXT      -> { /* 不写入 steps */ }
                case ITERATION_COMPLETED -> onCompositeCompleted(data, at, ctx, NODE_TYPE_ITERATION);
                case TEXT_CHUNK          -> onTextChunk(data, ctx);
                case WORKFLOW_FINISHED   -> onWorkflowFinished(data, at, ctx);
                case ERROR               -> onStreamError(data, at, ctx);
                case TTS_MESSAGE         -> onTtsMessage(data, at, ctx);
                case TTS_MESSAGE_END     -> onTtsMessageEnd(data, at, ctx);
                default -> { }
            }
        } catch (Exception e) {
            log.warn("解析 SSE 数据失败(不影响主流程): {}", e.getMessage());
        }
    }

    // ======================== workflow 级别 ========================

    private void onWorkflowStarted(JsonNode data, WorkflowStreamAuditContext ctx) {
        String id = getText(data, "id");
        if (id != null && !id.isBlank()) ctx.getRunId().set(id);
    }

    // ======================== 普通节点 ========================

    private void onNodeStarted(JsonNode data, long at, WorkflowStreamAuditContext ctx) {
        if (ctx.isResetFullTextOnNodeStarted()) {
            ctx.getFullText().set(new StringBuilder());
        }
        Map<String, Object> step = new LinkedHashMap<>();
        step.put(KEY_EVENT, NODE_STARTED);
        step.put(KEY_AT, at);
        putIfPresent(step, KEY_NODE_ID, getText(data, "node_id"));
        putIfPresent(step, KEY_NODE_TYPE, getText(data, "node_type"));
        putIfPresent(step, KEY_TITLE, getText(data, "title"));
        step.put(KEY_INDEX, getInt(data, "index", 0));
        putIfPresent(step, KEY_LOOP_ID, getText(data, "loop_id"));
        putIfPresent(step, KEY_ITERATION_ID, getText(data, "iteration_id"));
        if (data.has("inputs")) step.put(KEY_INPUTS, objectMapper.convertValue(data.path("inputs"), Object.class));
        ctx.getSteps().add(step);
    }

    private void onNodeFinished(JsonNode data, long at, WorkflowStreamAuditContext ctx) {
        Map<String, Object> step = new LinkedHashMap<>();
        step.put(KEY_EVENT, NODE_FINISHED);
        step.put(KEY_AT, at);
        putIfPresent(step, KEY_NODE_ID, getText(data, "node_id"));
        putIfPresent(step, KEY_NODE_TYPE, getText(data, "node_type"));
        putIfPresent(step, KEY_TITLE, getText(data, "title"));
        step.put(KEY_INDEX, getInt(data, "index", 0));
        putIfPresent(step, KEY_STATUS, getText(data, "status"));
        step.put(KEY_ELAPSED_TIME, getDouble(data, "elapsed_time", 0));
        putIfPresent(step, KEY_LOOP_ID, getText(data, "loop_id"));
        putIfPresent(step, KEY_ITERATION_ID, getText(data, "iteration_id"));
        putIfHas(data, step, KEY_INPUTS, "inputs");
        putIfHas(data, step, KEY_PROCESS_DATA, "process_data");
        putIfHas(data, step, KEY_OUTPUTS, "outputs");
        putIfPresent(step, KEY_ERROR, getText(data, "error"));
        putIfHas(data, step, KEY_EXECUTION_METADATA, "execution_metadata");
        ctx.getSteps().add(step);
    }

    // ======================== 复合节点（循环/迭代） ========================

    /** 循环/迭代开始：记录为 step。 */
    private void onCompositeStarted(JsonNode data, long at, WorkflowStreamAuditContext ctx,
                                    String eventType, String nodeType) {
        Map<String, Object> step = new LinkedHashMap<>();
        step.put(KEY_EVENT, eventType);
        step.put(KEY_AT, at);
        String nodeId = resolveNodeId(data, nodeType);
        putIfPresent(step, KEY_NODE_ID, nodeId);
        step.put(KEY_NODE_TYPE, nodeType);
        putIfPresent(step, KEY_TITLE, getText(data, "title"));
        if (data.has("inputs")) step.put(KEY_INPUTS, objectMapper.convertValue(data.path("inputs"), Object.class));
        if (data.has("metadata")) step.put("metadata", objectMapper.convertValue(data.path("metadata"), Object.class));
        ctx.getSteps().add(step);
    }

    /**
     * 循环/迭代结束：记录为 node_finished step。
     * 不设置 index 字段，因为 Dify 的复合节点事件不携带节点索引；
     * 下游通过 node_type 字段区分是否生成快照。
     */
    private void onCompositeCompleted(JsonNode data, long at, WorkflowStreamAuditContext ctx, String nodeType) {
        Map<String, Object> step = new LinkedHashMap<>();
        step.put(KEY_EVENT, NODE_FINISHED);
        step.put(KEY_AT, at);
        String nodeId = resolveNodeId(data, nodeType);
        putIfPresent(step, KEY_NODE_ID, nodeId);
        step.put(KEY_NODE_TYPE, nodeType);
        putIfPresent(step, KEY_TITLE, getText(data, "title"));
        putIfPresent(step, KEY_STATUS, getText(data, "status"));
        step.put(KEY_ELAPSED_TIME, getDouble(data, "elapsed_time", 0));
        putIfHas(data, step, KEY_OUTPUTS, "outputs");
        putIfHas(data, step, KEY_INPUTS, "inputs");
        putIfHas(data, step, KEY_EXECUTION_METADATA, "execution_metadata");
        ctx.getSteps().add(step);
    }

    /** 迭代节点 id 优先从 "id" 字段获取，兼容两种 Dify API 格式。 */
    private static String resolveNodeId(JsonNode data, String nodeType) {
        if (NODE_TYPE_ITERATION.equals(nodeType)) {
            String id = getText(data, "id");
            if (id != null && !id.isBlank()) return id;
        }
        return getText(data, "node_id");
    }

    // ======================== 其他事件 ========================

    private void onTextChunk(JsonNode data, WorkflowStreamAuditContext ctx) {
        String text = getText(data, "text");
        if (text != null) ctx.getFullText().get().append(text);
    }

    private void onWorkflowFinished(JsonNode data, long at, WorkflowStreamAuditContext ctx) {
        String id = getText(data, "id");
        if (id != null && !id.isBlank()) ctx.getRunId().set(id);
        String status = getText(data, "status");
        if (status != null) ctx.getStatus().set(status.toUpperCase());
        JsonNode outputs = data.path("outputs");
        if (outputs != null && outputs.isObject()) ctx.getOutputs().set(objectMapper.convertValue(outputs, Map.class));
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put(KEY_TOTAL_STEPS, getInt(data, "total_steps", 0));
        summary.put(KEY_TOTAL_TOKENS, getInt(data, "total_tokens", 0));
        summary.put("workflow_status", status);
        summary.put("workflow_error", data.has("error") && !data.path("error").isNull() ? data.path("error").asText(null) : null);
        ctx.getSummary().set(summary);
        Map<String, Object> step = new LinkedHashMap<>();
        step.put(KEY_EVENT, WORKFLOW_FINISHED);
        step.put(KEY_AT, at);
        putIfPresent(step, KEY_STATUS, status);
        step.put(KEY_TOTAL_STEPS, summary.get(KEY_TOTAL_STEPS));
        step.put(KEY_TOTAL_TOKENS, summary.get(KEY_TOTAL_TOKENS));
        putIfPresent(step, KEY_ERROR, data.has("error") && !data.path("error").isNull() ? data.path("error").asText(null) : null);
        ctx.getSteps().add(step);
    }

    private void onStreamError(JsonNode data, long at, WorkflowStreamAuditContext ctx) {
        Map<String, Object> step = new LinkedHashMap<>();
        step.put(KEY_EVENT, ERROR);
        step.put(KEY_AT, at);
        if (data != null) {
            if (data.has("message")) step.put("message", getText(data, "message"));
            else if (data.has("code")) step.put("code", getText(data, "code"));
            step.put("data", objectMapper.convertValue(data, Object.class));
        }
        ctx.getSteps().add(step);
    }

    private void onTtsMessage(JsonNode data, long at, WorkflowStreamAuditContext ctx) {
        Map<String, Object> step = new LinkedHashMap<>();
        step.put(KEY_EVENT, TTS_MESSAGE);
        step.put(KEY_AT, at);
        if (data != null) {
            putIfPresent(step, "message_id", getText(data, "message_id"));
            if (data.has("audio")) step.put("audio_length", data.path("audio").asText("").length());
        }
        ctx.getSteps().add(step);
    }

    private void onTtsMessageEnd(JsonNode data, long at, WorkflowStreamAuditContext ctx) {
        Map<String, Object> step = new LinkedHashMap<>();
        step.put(KEY_EVENT, TTS_MESSAGE_END);
        step.put(KEY_AT, at);
        if (data != null) putIfPresent(step, "message_id", getText(data, "message_id"));
        ctx.getSteps().add(step);
    }

    // ======================== JSON 工具方法 ========================

    private static String getText(JsonNode n, String key) {
        return (n != null && n.has(key)) ? n.path(key).asText(null) : null;
    }

    private static long getLong(JsonNode n, String key, long def) {
        return (n != null && n.has(key)) ? n.path(key).asLong(def) : def;
    }

    private static int getInt(JsonNode n, String key, int def) {
        return (n != null && n.has(key)) ? n.path(key).asInt(def) : def;
    }

    private static double getDouble(JsonNode n, String key, double def) {
        return (n != null && n.has(key)) ? n.path(key).asDouble(def) : def;
    }

    private static void putIfPresent(Map<String, Object> map, String key, Object value) {
        if (value != null) map.put(key, value);
    }

    private void putIfHas(JsonNode data, Map<String, Object> map, String eventKey, String jsonKey) {
        if (data == null || !data.has(jsonKey)) return;
        map.put(eventKey, objectMapper.convertValue(data.path(jsonKey), Object.class));
    }
}
