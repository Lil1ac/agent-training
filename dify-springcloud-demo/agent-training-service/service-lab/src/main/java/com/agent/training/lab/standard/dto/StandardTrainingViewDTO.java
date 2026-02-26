package com.agent.training.lab.standard.dto;

import lombok.Data;

import java.util.Map;
import java.util.UUID;

@Data
public class StandardTrainingViewDTO {
    private UUID taskId;
    private String taskName;
    private String taskDescription;
    private String difficulty;

    private StandardStepProtocolDTO protocol;
    private StudentStandardStateDTO state;

    private Map<String, Object> parameters;
    private Map<String, Object> taskGraphData;
}

