package com.dify.infra.app.chat.feedback.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

/**
 * 单条反馈项。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class FeedbackItem {

    private String id;

    @JsonProperty("app_id")
    private String appId;

    @JsonProperty("conversation_id")
    private String conversationId;

    @JsonProperty("message_id")
    private String messageId;

    private String rating;

    private String content;

    @JsonProperty("from_source")
    private String fromSource;

    @JsonProperty("from_end_user_id")
    private String fromEndUserId;

    @JsonProperty("from_account_id")
    private String fromAccountId;

    @JsonProperty("created_at")
    private String createdAt;

    @JsonProperty("updated_at")
    private String updatedAt;
}
