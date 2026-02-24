package com.dify.infra.console.response;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.Map;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class DifyWorkflowRunResponse {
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

