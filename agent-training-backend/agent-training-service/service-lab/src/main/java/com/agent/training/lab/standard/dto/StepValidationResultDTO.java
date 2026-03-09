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
        /** 节点类型，用于前端展示类型标签（如 NODE_EXISTS/FIELD_EQUALS 的节点类型） */
        private String nodeType;
        /** EDGE_EXISTS 时源/目标节点类型，用于前端展示「请连接「LLM」→「知识库检索」」 */
        private String sourceNodeType;
        private String targetNodeType;
    }
}

