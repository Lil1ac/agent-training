package com.dify.infra.app.workflow.run.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.Data;

/**
 * 获取 Workflow 执行情况返回体（GET /workflows/run/{workflow_run_id}）。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class WorkflowRunStatusResponse {

    private String id;

    @JsonProperty("workflow_id")
    private String workflowId;

    private String status;

    private JsonNode inputs;

    private JsonNode outputs;

    private String error;

    @JsonProperty("total_steps")
    private Integer totalSteps;

    @JsonProperty("total_tokens")
    private Integer totalTokens;

    @JsonProperty("created_at")
    private Long createdAt;

    @JsonProperty("finished_at")
    private Long finishedAt;

    @JsonProperty("elapsed_time")
    private Double elapsedTime;
}
