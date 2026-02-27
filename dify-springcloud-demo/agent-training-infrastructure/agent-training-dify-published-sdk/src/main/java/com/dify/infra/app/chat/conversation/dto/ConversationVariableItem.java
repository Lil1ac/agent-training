package com.dify.infra.app.chat.conversation.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

/**
 * 对话中的变量项。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class ConversationVariableItem {

    private String id;

    private String name;

    @JsonProperty("value_type")
    private String valueType;

    private String value;

    private String description;

    @JsonProperty("created_at")
    private Long createdAt;

    @JsonProperty("updated_at")
    private Long updatedAt;
}
