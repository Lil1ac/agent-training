package com.agent.training.lab.core.dto;

import lombok.Data;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Data
public class StudentStandardStateDTO {
    private UUID id;
    private UUID userId;
    private UUID taskId;
    /** 本次进度/运行使用的不可变任务发布版本；历史未知版本为 null。 */
    private UUID taskVersionId;
    /** 实训任务状态：NOT_STARTED | IN_PROGRESS | SUBMITTED */
    private String status;
    private Integer currentStepIndex;
    private List<String> completedSteps;
    private Object graphData;
    private String protocolVersion;
    private long graphRevision;
    private UUID submittedRunId;
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;
}

