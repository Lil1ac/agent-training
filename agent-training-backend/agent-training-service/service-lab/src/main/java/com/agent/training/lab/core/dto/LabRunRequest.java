package com.agent.training.lab.core.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 标准/实验、普通/聊天、流式/阻塞共用的实训运行请求。
 */
@Data
public class LabRunRequest {
    /** 同一次运行的重发沿用此 ID，显式重新运行时生成新 ID。 */
    private UUID requestId;
    private UUID userId;
    private UUID taskId;
    private Object inputs;
    private Map<String, Object> graph;

    // Chat 模式字段
    private String query;
    private List<Object> files;
    @JsonProperty("conversation_id")
    private String conversationId;
    @JsonProperty("parent_message_id")
    private String parentMessageId;
    @JsonProperty("environment_variables")
    private List<Object> environmentVariables;
    @JsonProperty("conversation_variables")
    private List<Object> conversationVariables;
}
