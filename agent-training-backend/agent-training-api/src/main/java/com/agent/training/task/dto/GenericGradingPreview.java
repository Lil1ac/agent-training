package com.agent.training.task.dto;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.Map;
import java.util.UUID;

/** Task 为 Lab 校验出的临时试判配置，不属于任何发布版本。 */
public record GenericGradingPreview(Map<String, Object> graph, GenericGradingConfig config, Receipt receipt) {
    public GenericGradingPreview(Map<String, Object> graph, GenericGradingConfig config) {
        this(graph, config, null);
    }

    /** 仅在 Task 和 Lab 间传递。学生和教师接口均不接受客户端提交的试评结论。 */
    public record Receipt(String digest, UUID attempt) {}
    public record Completion(Receipt receipt, boolean passed) {}

    public record Request(UUID datasetId, UUID judgeModelId, JsonNode testCase, JsonNode practice, boolean useTemplate) {
        public Request(UUID datasetId, UUID judgeModelId, JsonNode testCase, JsonNode practice) {
            this(datasetId, judgeModelId, testCase, practice, false);
        }

        public Request(UUID datasetId, UUID judgeModelId, JsonNode testCase) {
            this(datasetId, judgeModelId, testCase, null);
        }
    }
}
