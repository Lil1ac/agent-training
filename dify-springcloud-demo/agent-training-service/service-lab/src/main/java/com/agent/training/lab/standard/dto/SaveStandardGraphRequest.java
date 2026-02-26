package com.agent.training.lab.standard.dto;

import lombok.Data;

import java.util.UUID;

@Data
public class SaveStandardGraphRequest {
    private UUID userId;
    private UUID taskId;
    private Object graphData;
}

