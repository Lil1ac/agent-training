package com.dify.infra.app.training.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * Response from the blocking execution endpoint.
 */
@Data
public class TrainingWorkflowBlockingResponse {
    private String status;
    private Map<String, Object> outputs;

    @JsonProperty("node_executions")
    private List<JsonNode> nodeExecutions;

    private String error;
}
