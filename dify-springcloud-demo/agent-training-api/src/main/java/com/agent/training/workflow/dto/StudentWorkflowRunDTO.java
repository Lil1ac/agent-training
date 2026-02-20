package com.agent.training.workflow.dto;

import lombok.Data;
import java.util.Map;
import java.util.UUID;
import com.agent.training.execution.dto.ExecutionTraceDTO;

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
