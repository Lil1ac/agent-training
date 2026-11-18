package com.agent.training.common.workflow.stream;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.LinkedHashMap;
import java.util.Map;

import static com.agent.training.common.workflow.stream.StreamEventType.*;

/**
 * 解析 Dify 高级聊天工作流（advanced-chat）SSE 事件。
 * 支持：message / agent_message（流式回复）、message_end（元数据）、workflow_started / node_* / workflow_finished /
 * 循环和迭代的容器起止 / text_chunk / error / tts_message / tts_message_end / ping。
 */
public class ChatWorkflowStreamEventParser {

    private static final Logger log = LoggerFactory.getLogger(ChatWorkflowStreamEventParser.class);

    private final WorkflowStreamEventParser workflowParser;
    private final ObjectMapper objectMapper;

    public ChatWorkflowStreamEventParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.workflowParser = new WorkflowStreamEventParser(objectMapper);
    }

    /**
     * 解析单条 SSE 事件。聊天流中部分事件（如 message）的 payload 在根节点，无 data 子对象。
     *
     * @param eventType SSE event 类型
     * @param root      整条 data: 的 JSON 根（用于 message / message_end 从根取 answer、metadata）
     * @param ctx       审计上下文
     */
    public void parseEvent(String eventType, JsonNode root, WorkflowStreamAuditContext ctx) {
        if (eventType != null && PING.equals(eventType)) return;
        if (root == null || !root.isObject()) return;

        try {
            String ev = eventType != null ? eventType : "";
            switch (ev) {
                case MESSAGE:
                case AGENT_MESSAGE:
                    onMessage(root, ctx);
                    break;
                case MESSAGE_END:
                    onMessageEnd(root, ctx);
                    break;
                case TTS_MESSAGE:
                case TTS_MESSAGE_END:
                    workflowParser.parseEvent(ev, root, ctx);
                    break;
                case WORKFLOW_STARTED:
                case NODE_STARTED:
                case NODE_FINISHED:
                // 两种工作流使用相同的容器事件结构，回看需要保留起止和输出。
                case LOOP_STARTED:
                case LOOP_COMPLETED:
                case ITERATION_STARTED:
                case ITERATION_COMPLETED:
                case TEXT_CHUNK:
                case WORKFLOW_FINISHED:
                case ERROR: {
                    JsonNode data = root.path("data");
                    if (data != null && data.isObject()) {
                        workflowParser.parseEvent(eventType, data, ctx);
                    }
                    break;
                }
                default:
                    break;
            }
        } catch (Exception e) {
            log.warn("解析聊天工作流 SSE 数据失败(不影响主流程): {}", e.getMessage());
        }
    }

    /**
     * 流式回复块：answer 在根节点，追加到 fullText；同时提取 conversation_id 供审计上下文使用。
     */
    private void onMessage(JsonNode root, WorkflowStreamAuditContext ctx) {
        String answer = getText(root, "answer");
        if (answer != null && !answer.isEmpty()) {
            ctx.getFullText().get().append(answer);
        }
        // conversation_id 在 message 事件根节点出现，首条消息即携带
        String conversationId = root.has("conversation_id") ? root.path("conversation_id").asText(null) : null;
        if (conversationId != null && !conversationId.isBlank()) {
            ctx.getConversationId().set(conversationId);
        }
    }

    /**
     * 消息结束：metadata 含 usage 等，可合并进 summary。
     * conversation_id 已由父类 parseEvent 顶部统一提取，无需重复处理。
     */
    private void onMessageEnd(JsonNode root, WorkflowStreamAuditContext ctx) {
        JsonNode metadata = root.path("metadata");
        if (metadata == null || !metadata.isObject()) return;
        Map<String, Object> summary = ctx.getSummary().get();
        if (summary == null) summary = new LinkedHashMap<>();
        try {
            if (metadata.has("usage")) {
                summary.put("message_end_usage", objectMapper.convertValue(metadata.path("usage"), Map.class));
            }
        } catch (Exception e) {
            log.debug("合并 message_end metadata 失败: {}", e.getMessage());
        }
        ctx.getSummary().set(summary);
    }

    private static String getText(JsonNode n, String key) {
        return (n != null && n.has(key)) ? n.path(key).asText(null) : null;
    }
}
