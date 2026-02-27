package com.dify.infra.app.chat.conversation.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.Map;

/**
 * 会话列表中的单项。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class ConversationListItem {

    private String id;

    private String name;

    private Map<String, Object> inputs;

    private String status;

    private String introduction;

    @JsonProperty("created_at")
    private Long createdAt;

    @JsonProperty("updated_at")
    private Long updatedAt;
}
