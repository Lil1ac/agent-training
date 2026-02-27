package com.dify.infra.app.chat.conversation.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

/**
 * 会话重命名请求体。对应 API：POST /conversations/{conversation_id}/name。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class ConversationRenameRequest {

    private String user;

    private String name;

    private Boolean autoGenerate;
}
