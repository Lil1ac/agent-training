package com.agent.training.lab.standard.dto;

import lombok.Data;

import java.util.UUID;

@Data
public class ResetStandardStateRequest {
    private UUID userId;
    private UUID taskId;
}
