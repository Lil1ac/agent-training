package com.dify.infra.app.chat.message.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

/**
 * 阻塞模式下的完整聊天响应。对应 API：POST /chat-messages，response_mode=blocking。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class ChatCompletionResponse {

    private String event;

    @JsonProperty("task_id")
    private String taskId;

    private String id;

    @JsonProperty("message_id")
    private String messageId;

    @JsonProperty("conversation_id")
    private String conversationId;

    private String mode;

    private String answer;

    private ResponseMetadata metadata;

    @JsonProperty("created_at")
    private Long createdAt;
}
