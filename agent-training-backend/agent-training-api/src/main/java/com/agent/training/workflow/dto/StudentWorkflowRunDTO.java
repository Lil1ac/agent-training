package com.agent.training.workflow.dto;

import lombok.Data;
import java.util.Map;
import java.util.UUID;

@Data
public class StudentWorkflowRunDTO {
    // Request fields
    private UUID userId;
    private UUID taskId;
    private Object inputs;
    private Map<String, Object> graph;

    // Response fields
    private String traceId;
    private String runId;
    private String status;
    private Object outputs;
    private String error;
    private Long durationMs;
}
