package com.dify.infra.app.workflow.run.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

/**
 * 执行 Workflow 返回体（blocking）。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class WorkflowRunResponse {

    @JsonProperty("workflow_run_id")
    private String workflowRunId;

    @JsonProperty("task_id")
    private String taskId;

    private WorkflowRunData data;
}
