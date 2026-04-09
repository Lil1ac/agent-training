package com.agent.training.lab.core.dto;

import lombok.Data;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * 统一的学生实训状态 DTO（合并 StudentStandardStateDTO + StudentWorkflowDTO）
 */
@Data
public class LabStateDTO {
    private UUID id;
    private UUID userId;
    private UUID taskId;
    private String name;
    private String status;          // NOT_STARTED | IN_PROGRESS | SUBMITTED
    private Integer currentStepIndex;
    private List<String> completedSteps;
    private Object graphData;
    private String protocolVersion;
    private String lastRunId;
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;
    private String mode;           // "standard" 或 "experiment"
}
