package com.dify.infra.app.training.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.Map;

/**
 * Request body for Training API direct workflow execution.
 */
@Data
public class TrainingWorkflowRequest {

    private Map<String, Object> graph;

    private Map<String, Object> inputs;

    @JsonProperty("user_id")
    private String userId;

    @JsonProperty("tenant_id")
    private String tenantId;
}
