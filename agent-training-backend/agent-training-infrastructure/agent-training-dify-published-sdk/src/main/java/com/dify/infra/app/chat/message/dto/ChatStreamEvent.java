package com.dify.infra.app.chat.message.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.Data;

/**
 * 聊天 SSE 流式事件（data: {...} 的 JSON）。event 类型多样，用 data 承载未映射字段。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class ChatStreamEvent {

    private String event;

    @JsonProperty("task_id")
    private String taskId;

    @JsonProperty("message_id")
    private String messageId;

    @JsonProperty("conversation_id")
    private String conversationId;

    /** 当前 chunk 的回复片段。 */
    private String answer;

    /** 未映射的其余字段。 */
    private JsonNode data;
}
