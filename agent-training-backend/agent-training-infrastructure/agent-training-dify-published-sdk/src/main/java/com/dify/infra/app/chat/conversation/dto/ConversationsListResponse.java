package com.dify.infra.app.chat.conversation.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;

/**
 * 获取会话列表响应。对应 API：GET /conversations。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class ConversationsListResponse {

    private Integer limit;

    @JsonProperty("has_more")
    private Boolean hasMore;

    private List<ConversationListItem> data;
}
