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
    /** 本次进度/运行使用的不可变任务发布版本；历史未知版本为 null。 */
    private UUID taskVersionId;
    private String name;
    private String status;          // NOT_STARTED | IN_PROGRESS | SUBMITTED
    private Integer currentStepIndex;
    private List<String> completedSteps;
    private Object graphData;
    private String protocolVersion;
    private String lastRunId;
    /** 阻塞运行本次受理的 ID，审计投递完成后才会进入 lastRunId。 */
    private UUID runId;
    /** 阻塞响应的运行已结束时，轨迹仍可能等待 Execution 落库。 */
    private Boolean auditDelivered;
    private long graphRevision;
    private UUID submittedRunId;
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;
    private String mode;           // "standard" 或 "experiment"
}
