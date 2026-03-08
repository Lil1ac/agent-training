package com.dify.infra.app.chat.conversation.dto;

import lombok.Data;

/**
 * 删除会话请求体。对应 API：DELETE /conversations/{conversation_id}。
 */
@Data
public class DeleteConversationRequest {

    private String user;
}
