package com.agent.training.workflow.dto;

import lombok.Data;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;
import java.util.List;

@Data
public class StudentWorkflowDTO {
    private UUID id;
    private UUID userId;
    private UUID taskId;
    private String name;
    private Map<String, Object> graphData;
    private List<Object> completedSteps;
    private String hash;
    private String lastRunId;
    private String status;
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;
}
