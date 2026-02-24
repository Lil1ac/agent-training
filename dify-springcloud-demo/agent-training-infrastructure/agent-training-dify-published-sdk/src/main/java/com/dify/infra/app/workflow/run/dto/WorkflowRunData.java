package com.dify.infra.app.workflow.run.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.Data;

/**
 * Workflow 执行结果 data 字段（blocking 返回）。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class WorkflowRunData {

    private String id;

    @JsonProperty("workflow_id")
    private String workflowId;

    private String status;

    private JsonNode outputs;

    private String error;

    @JsonProperty("elapsed_time")
    private Double elapsedTime;

    @JsonProperty("total_tokens")
    private Integer totalTokens;

    @JsonProperty("total_steps")
    private Integer totalSteps;

    @JsonProperty("created_at")
    private Long createdAt;

    @JsonProperty("finished_at")
    private Long finishedAt;
}
