package com.agent.training.lab.standard.dto;

import lombok.Data;

import java.util.List;

@Data
public class StepValidationResultDTO {
    private boolean passed;
    private List<ValidationErrorDTO> errors;

    @Data
    public static class ValidationErrorDTO {
        private String code;
        private String message;
        private String nodeId;
        private String fieldPath;
    }
}

