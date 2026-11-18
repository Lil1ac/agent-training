package com.agent.training.task.dto;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.Map;
import java.util.UUID;

/** Task 为 Lab 校验出的临时试判配置，不属于任何发布版本。 */
public record GenericGradingPreview(Map<String, Object> graph, GenericGradingConfig config) {
    public record Request(UUID datasetId, UUID judgeModelId, JsonNode testCase) {}
}
