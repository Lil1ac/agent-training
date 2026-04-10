package com.agent.training.execution.dto;

import lombok.Data;
import java.util.List;
import java.util.UUID;

@Data
public class DashboardStatsBatchRequest {
    private UUID userId;
    private List<UUID> taskIds;
}