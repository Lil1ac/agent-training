package com.agent.training.lab.standard.dto;

import lombok.Data;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Data
public class StudentStandardStateDTO {
    private UUID id;
    private UUID userId;
    private UUID taskId;
    private Integer currentStepIndex;
    private List<String> completedSteps;
    private Object graphData;
    private String protocolVersion;
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;
}

