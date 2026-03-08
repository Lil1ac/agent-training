package com.agent.training.user.dto;

import lombok.Data;

import java.io.Serializable;
import java.time.OffsetDateTime;
import java.util.UUID;

@Data
public class AuditLogDTO implements Serializable {
    private Long id;
    private UUID operatorId;
    private String action;
    private String targetId;
    private String summary;
    private String ip;
    private OffsetDateTime createdAt;
}
