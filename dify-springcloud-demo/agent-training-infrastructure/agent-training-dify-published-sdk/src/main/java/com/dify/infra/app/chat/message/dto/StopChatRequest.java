package com.dify.infra.app.chat.message.dto;

import lombok.Data;

/**
 * 停止聊天响应请求体。对应 API：POST /chat-messages/{task_id}/stop。
 */
@Data
public class StopChatRequest {

    /** 用户标识，必须和发送消息时传入的 user 一致。 */
    private String user;
}
