package com.dify.infra.console.request;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;
import lombok.Builder;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;

import java.util.List;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class DifyWorkflowRunRequest {
    /**
     * 输入参数
     */
    private Object inputs;

    /**
     * 响应模式: "streaming" or "blocking"
     */
    @JsonProperty("response_mode")
    private String responseMode;

    /**
     * 用户标识
     */
    private String user;

    /**
     * 文件列表
     */
    private List<Object> files;

    /**
     * 图结构 (用于 Sync-Before-Run)
     */
    private Map<String, Object> graph;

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
