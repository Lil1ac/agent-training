package com.agent.training.task.model;

import lombok.Data;

@Data
public class SyncWorkflowRequest {
    private String workflowId;
    private String appId;
    private String userId;
    private String taskId;
}
