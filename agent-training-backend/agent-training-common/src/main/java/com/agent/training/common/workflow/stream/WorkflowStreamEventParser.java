package com.agent.training.common.workflow.stream;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 解析 Dify 工作流 SSE 事件，填充 {@link WorkflowStreamAuditContext}。
 * 支持：workflow_started / node_started / node_finished / text_chunk / workflow_finished / error /
 * tts_message / tts_message_end / ping（与 DIFY 工作流 API 文档一致）；
 * 循环节点：loop_started / loop_next / loop_completed。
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
     *
     * @param eventType SSE event 类型
     * @param data      SSE data 节点（可为 null）
     * @param ctx       审计上下文
     */
    public void parseEvent(String eventType, JsonNode data, WorkflowStreamAuditContext ctx) {
        if ("ping".equals(eventType != null ? eventType : "")) return;
        if (data == null || !data.isObject()) return;
        String cid = getText(data, "conversation_id");
        if (cid != null && !cid.isBlank()) ctx.getConversationId().set(cid);
        long at = getLong(data, "created_at", System.currentTimeMillis() / 1000);
        try {
            switch (eventType != null ? eventType : "") {
                case "workflow_started" -> onWorkflowStarted(data, ctx);
                case "node_started" -> onNodeStarted(data, at, ctx);
                case "node_finished" -> onNodeFinished(data, at, ctx);
                case "loop_started" -> onLoopStarted(data, at, ctx);
                case "loop_next" -> onLoopNext(data, at, ctx);
                case "loop_completed" -> onLoopCompleted(data, at, ctx);
                case "iteration_started" -> onIterationStarted(data, at, ctx);
                case "iteration_next" -> onIterationNext(data, at, ctx);
                case "iteration_completed" -> onIterationCompleted(data, at, ctx);
                case "text_chunk" -> onTextChunk(data, ctx);
                case "workflow_finished" -> onWorkflowFinished(data, at, ctx);
                case "error" -> onStreamError(data, at, ctx);
                case "tts_message" -> onTtsMessage(data, at, ctx);
                case "tts_message_end" -> onTtsMessageEnd(data, at, ctx);
                default -> { }
            }
        } catch (Exception e) {
            log.warn("解析 SSE 数据失败(不影响主流程): {}", e.getMessage());
        }
    }

    private void onWorkflowStarted(JsonNode data, WorkflowStreamAuditContext ctx) {
        String id = getText(data, "id");
        if (id != null && !id.isBlank()) ctx.getRunId().set(id);
    }

    private void onNodeStarted(JsonNode data, long at, WorkflowStreamAuditContext ctx) {
        if (ctx.isResetFullTextOnNodeStarted()) {
            ctx.getFullText().set(new StringBuilder());
        }
        Map<String, Object> step = new LinkedHashMap<>();
        step.put("event", "node_started");
        step.put("at", at);
        putIfPresent(step, "node_id", getText(data, "node_id"));
        putIfPresent(step, "node_type", getText(data, "node_type"));
        putIfPresent(step, "title", getText(data, "title"));
        step.put("index", getInt(data, "index", 0));
        putIfPresent(step, "loop_id", getText(data, "loop_id"));
        putIfPresent(step, "iteration_id", getText(data, "iteration_id"));
        if (data.has("inputs")) step.put("inputs", objectMapper.convertValue(data.path("inputs"), Object.class));
        ctx.getSteps().add(step);
    }

    private void onNodeFinished(JsonNode data, long at, WorkflowStreamAuditContext ctx) {
        Map<String, Object> step = new LinkedHashMap<>();
        step.put("event", "node_finished");
        step.put("at", at);
        putIfPresent(step, "node_id", getText(data, "node_id"));
        putIfPresent(step, "node_type", getText(data, "node_type"));
        putIfPresent(step, "title", getText(data, "title"));
        step.put("index", getInt(data, "index", 0));
        putIfPresent(step, "status", getText(data, "status"));
        step.put("elapsed_time", getDouble(data, "elapsed_time", 0));
        putIfPresent(step, "loop_id", getText(data, "loop_id"));
        putIfPresent(step, "iteration_id", getText(data, "iteration_id"));
        putIfHas(data, step, "inputs", "inputs");
        putIfHas(data, step, "process_data", "process_data");
        putIfHas(data, step, "outputs", "outputs");
        putIfPresent(step, "error", getText(data, "error"));
        putIfHas(data, step, "execution_metadata", "execution_metadata");
        ctx.getSteps().add(step);
    }

    /** 循环开始：记录为 step，与前端 loop_started 展示一致。 */
    private void onLoopStarted(JsonNode data, long at, WorkflowStreamAuditContext ctx) {
        Map<String, Object> step = new LinkedHashMap<>();
        step.put("event", "loop_started");
        step.put("at", at);
        putIfPresent(step, "node_id", getText(data, "node_id"));
        step.put("node_type", "loop");
        putIfPresent(step, "title", getText(data, "title"));
        if (data.has("inputs")) step.put("inputs", objectMapper.convertValue(data.path("inputs"), Object.class));
        if (data.has("metadata")) step.put("metadata", objectMapper.convertValue(data.path("metadata"), Object.class));
        ctx.getSteps().add(step);
    }

    /** 循环进入下一轮：不写入 steps，避免覆盖循环卡片状态；仅做顺序上的占位忽略。 */
    private void onLoopNext(JsonNode data, long at, WorkflowStreamAuditContext ctx) {
        // 不添加 step，parsedLogs 中只保留 loop_started 与 loop_completed（node_finished）
    }

    /** 循环结束：记录为 step，含 outputs（含 loop_round）、execution_metadata（含 loop_duration_map 等）。 */
    private void onLoopCompleted(JsonNode data, long at, WorkflowStreamAuditContext ctx) {
        Map<String, Object> step = new LinkedHashMap<>();
        step.put("event", "node_finished");
        step.put("at", at);
        putIfPresent(step, "node_id", getText(data, "node_id"));
        step.put("node_type", "loop");
        putIfPresent(step, "title", getText(data, "title"));
        putIfPresent(step, "status", getText(data, "status"));
        step.put("elapsed_time", getDouble(data, "elapsed_time", 0));
        if (data.has("outputs")) {
            Map<String, Object> outputs = objectMapper.convertValue(data.path("outputs"), Map.class);
            step.put("outputs", outputs);
            if (outputs != null && outputs.containsKey("loop_round")) {
                step.put("loop_round", outputs.get("loop_round"));
            }
        }
        putIfHas(data, step, "inputs", "inputs");
        putIfHas(data, step, "execution_metadata", "execution_metadata");
        ctx.getSteps().add(step);
    }

    /** 迭代开始：记录为 step，与前端 iteration_started 展示一致（参考 loop_started）。 */
    private void onIterationStarted(JsonNode data, long at, WorkflowStreamAuditContext ctx) {
        Map<String, Object> step = new LinkedHashMap<>();
        step.put("event", "iteration_started");
        step.put("at", at);
        String nodeId = getText(data, "id");
        if (nodeId == null || nodeId.isBlank()) nodeId = getText(data, "node_id");
        putIfPresent(step, "node_id", nodeId);
        step.put("node_type", "iteration");
        putIfPresent(step, "title", getText(data, "title"));
        if (data.has("inputs")) step.put("inputs", objectMapper.convertValue(data.path("inputs"), Object.class));
        if (data.has("metadata")) step.put("metadata", objectMapper.convertValue(data.path("metadata"), Object.class));
        ctx.getSteps().add(step);
    }

    /** 迭代进入下一轮：不写入 steps（参考 loop_next）。 */
    private void onIterationNext(JsonNode data, long at, WorkflowStreamAuditContext ctx) {
    }

    /** 迭代结束：记录为 step，含 outputs、execution_metadata（参考 loop_completed）。 */
    private void onIterationCompleted(JsonNode data, long at, WorkflowStreamAuditContext ctx) {
        Map<String, Object> step = new LinkedHashMap<>();
        step.put("event", "node_finished");
        step.put("at", at);
        String nodeId = getText(data, "node_id");
        if (nodeId == null || nodeId.isBlank()) nodeId = getText(data, "id");
        putIfPresent(step, "node_id", nodeId);
        step.put("node_type", "iteration");
        putIfPresent(step, "title", getText(data, "title"));
        putIfPresent(step, "status", getText(data, "status"));
        step.put("elapsed_time", getDouble(data, "elapsed_time", 0));
        putIfHas(data, step, "outputs", "outputs");
        putIfHas(data, step, "inputs", "inputs");
        putIfHas(data, step, "execution_metadata", "execution_metadata");
        ctx.getSteps().add(step);
    }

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
        summary.put("total_steps", getInt(data, "total_steps", 0));
        summary.put("total_tokens", getInt(data, "total_tokens", 0));
        summary.put("workflow_status", status);
        summary.put("workflow_error", data.has("error") && !data.path("error").isNull() ? data.path("error").asText(null) : null);
        ctx.getSummary().set(summary);
        Map<String, Object> step = new LinkedHashMap<>();
        step.put("event", "workflow_finished");
        step.put("at", at);
        step.put("status", status);
        step.put("total_steps", summary.get("total_steps"));
        step.put("total_tokens", summary.get("total_tokens"));
        putIfPresent(step, "error", data.has("error") && !data.path("error").isNull() ? data.path("error").asText(null) : null);
        ctx.getSteps().add(step);
    }

    private void onStreamError(JsonNode data, long at, WorkflowStreamAuditContext ctx) {
        Map<String, Object> step = new LinkedHashMap<>();
        step.put("event", "error");
        step.put("at", at);
        if (data != null) {
            if (data.has("message")) step.put("message", getText(data, "message"));
            else if (data.has("code")) step.put("code", getText(data, "code"));
            step.put("data", objectMapper.convertValue(data, Object.class));
        }
        ctx.getSteps().add(step);
    }

    /** TTS 音频块：记录为 step，payload 可能在 data 或根。 */
    private void onTtsMessage(JsonNode data, long at, WorkflowStreamAuditContext ctx) {
        Map<String, Object> step = new LinkedHashMap<>();
        step.put("event", "tts_message");
        step.put("at", at);
        if (data != null) {
            putIfPresent(step, "message_id", getText(data, "message_id"));
            if (data.has("audio")) step.put("audio_length", data.path("audio").asText("").length());
        }
        ctx.getSteps().add(step);
    }

    /** TTS 结束：记录为 step。 */
    private void onTtsMessageEnd(JsonNode data, long at, WorkflowStreamAuditContext ctx) {
        Map<String, Object> step = new LinkedHashMap<>();
        step.put("event", "tts_message_end");
        step.put("at", at);
        if (data != null) putIfPresent(step, "message_id", getText(data, "message_id"));
        ctx.getSteps().add(step);
    }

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
