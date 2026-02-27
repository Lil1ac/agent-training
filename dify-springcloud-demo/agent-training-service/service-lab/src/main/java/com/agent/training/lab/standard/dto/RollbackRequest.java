package com.agent.training.lab.standard.dto;

import lombok.Data;

import java.util.Map;
import java.util.UUID;

@Data
public class RollbackRequest {
    private UUID userId;
    private UUID taskId;
    private UUID traceId;
    private String nodeId;
    /** 可选：用户修改后的 inputs，若为空则使用快照中的 inputs */
    private Map<String, Object> modifiedInputs;
}
