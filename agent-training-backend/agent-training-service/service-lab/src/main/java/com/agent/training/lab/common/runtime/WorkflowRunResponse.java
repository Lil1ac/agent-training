package com.agent.training.lab.common.runtime;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.Map;

/** 普通执行与旧聊天执行共用的阻塞结果，沿用已有前端和审计字段。 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class WorkflowRunResponse {
    private String id;

    @JsonProperty("workflow_run_id")
    private String workflowRunId;

    private String task_id;

    private String status;

    private Map<String, Object> data;

    private String error;

    private Map<String, Object> inputs;

    private Map<String, Object> outputs;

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
