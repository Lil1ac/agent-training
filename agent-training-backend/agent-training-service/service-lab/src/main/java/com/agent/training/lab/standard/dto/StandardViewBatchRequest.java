package com.agent.training.lab.standard.dto;

import lombok.Data;

import java.util.List;
import java.util.UUID;

/**
 * 批量获取标准演练视图的请求体
 */
@Data
public class StandardViewBatchRequest {
    private UUID userId;
    private List<UUID> taskIds;
}