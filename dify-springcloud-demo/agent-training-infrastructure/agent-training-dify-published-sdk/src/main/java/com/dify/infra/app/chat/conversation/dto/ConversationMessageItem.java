package com.dify.infra.app.chat.conversation.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * 会话中的单条消息。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class ConversationMessageItem {

    private String id;

    @JsonProperty("conversation_id")
    private String conversationId;

    private Map<String, Object> inputs;

    private String query;

    private String answer;

    @JsonProperty("message_files")
    private List<Object> messageFiles;

    private Object feedback;

    @JsonProperty("retriever_resources")
    private List<Object> retrieverResources;

    @JsonProperty("created_at")
    private Long createdAt;
}
