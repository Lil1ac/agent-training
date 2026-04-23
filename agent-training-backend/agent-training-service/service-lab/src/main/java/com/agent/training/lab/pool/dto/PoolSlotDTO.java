package com.agent.training.lab.pool.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * 工作流 App 池单槽位信息（供管理 API 展示）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PoolSlotDTO {

    private String appId;
    private String name;
    private String appMode;
    private String status;
    private OffsetDateTime lockedAt;
    private UUID lockedByUserId;
}
