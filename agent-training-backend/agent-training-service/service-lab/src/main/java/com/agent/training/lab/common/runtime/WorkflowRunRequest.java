package com.agent.training.lab.common.runtime;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;
import lombok.Builder;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;

/** 工作流输入已在准入阶段完成附件解析，后续仅保留正文和会话标识。 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class WorkflowRunRequest {
    /**
     * 输入参数
     */
    private Object inputs;

    private java.util.UUID baseRunId;

    /**
     * 聊天查询语句 (Chat App)
     */
    private String query;

    /**
     * 会话ID (Chat App)
     */
    @JsonProperty("conversation_id")
    private String conversationId;

    /**
     * 父消息ID，多轮对话时用于关联上一轮助手消息
     */
    @JsonProperty("parent_message_id")
    private String parentMessageId;
}
