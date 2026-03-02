package com.agent.training.lab.standard.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.UUID;

@Data
public class RunStandardRequest {
    private UUID userId;
    private UUID taskId;
    private Object inputs;
    /** 聊天工作流：用户输入消息 */
    private String query;
    /** 聊天工作流：会话 ID，多轮对话时必传 */
    @JsonProperty("conversation_id")
    private String conversationId;
    /** 聊天工作流：父消息 ID，多轮对话时关联上一轮助手消息 */
    @JsonProperty("parent_message_id")
    private String parentMessageId;
}

