package com.dify.infra.console.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;
import java.util.Map;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class DifyWorkflowDraft {
    private String id;
    private Map<String, Object> graph;
    private Map<String, Object> features;

    /** 环境变量，workflow 与 advanced-chat 均可使用 */
    @JsonProperty("environment_variables")
    private List<Object> environmentVariables;

    /** 会话变量，仅聊天工作流（advanced-chat）时使用 */
    @JsonProperty("conversation_variables")
    private List<Object> conversationVariables;

    private Long created_at;
    private Long updated_at;
    private Object created_by;
    private Object updated_by;
    private String hash;
}

