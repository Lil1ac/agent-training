package com.agent.training.common.audit;

import lombok.Data;

import java.util.UUID;

/**
 * 操作审计记录请求体，用于跨服务上报审计（如 POST /api/audit/record）。
 */
@Data
public class AuditRecordRequest {

    private UUID operatorId;
    private String action;
    private String targetId;
    private String summary;
    private String ip;
}
