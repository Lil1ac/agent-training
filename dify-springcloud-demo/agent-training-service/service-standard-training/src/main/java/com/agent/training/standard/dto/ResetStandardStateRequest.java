package com.agent.training.standard.dto;

import lombok.Data;

import java.util.UUID;

@Data
public class ResetStandardStateRequest {
    private UUID userId;
    private UUID taskId;
}
