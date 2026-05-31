package com.agent.training.lab.core.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 统一的实训运行请求 DTO（合并 RunStandardRequest + StudentWorkflowRunDTO + StudentWorkflowChatRunDTO）
 */
@Data
public class LabRunRequest {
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
