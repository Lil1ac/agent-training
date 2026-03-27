package com.agent.training.lab.pool.dto;

import lombok.Data;

import java.time.OffsetDateTime;
import java.util.UUID;

@Data
public class PoolAuditRecord {
    private UUID id;
    private String appId;
    private String appMode;
    private String action;
    private UUID operatorUserId;
    private String reason;
    private String beforeStatus;
    private String afterStatus;
    private OffsetDateTime createdAt;
}
