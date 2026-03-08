package com.agent.training.lab.standard.dto;

import lombok.Data;

import java.util.List;
import java.util.UUID;

@Data
public class DebugStateDTO {
    private UUID sessionId;
    private String state; // RUNNING | PAUSED | COMPLETED | FAILED
    private String currentNodeId;
    private List<String> breakpoints;
}
