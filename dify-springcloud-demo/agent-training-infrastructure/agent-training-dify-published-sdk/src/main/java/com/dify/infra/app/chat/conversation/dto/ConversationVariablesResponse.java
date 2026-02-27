package com.dify.infra.app.chat.conversation.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;

/**
 * 获取对话变量响应。对应 API：GET /conversations/{conversation_id}/variables。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class ConversationVariablesResponse {

    private Integer limit;

    @JsonProperty("has_more")
    private Boolean hasMore;

    private List<ConversationVariableItem> data;
}
