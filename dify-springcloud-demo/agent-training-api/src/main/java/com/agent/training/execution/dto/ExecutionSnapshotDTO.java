package com.agent.training.execution.dto;

import lombok.Data;

import java.time.OffsetDateTime;
import java.util.UUID;

@Data
public class ExecutionSnapshotDTO {
    private UUID id;
    private UUID executionTraceId;
    private UUID userId;
    private UUID taskId;
    private String nodeId;
    private Integer nodeIndex;
    private Object snapshotData;
    private OffsetDateTime createdAt;
}
