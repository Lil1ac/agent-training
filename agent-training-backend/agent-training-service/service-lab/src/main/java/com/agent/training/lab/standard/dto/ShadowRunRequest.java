package com.agent.training.lab.standard.dto;

import lombok.Data;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Data
public class ShadowRunRequest {
    private UUID userId;
    private UUID taskId;
    /** 至少两组输入，分别用于分支 A 和 B */
    private List<Map<String, Object>> variantInputs;
}
