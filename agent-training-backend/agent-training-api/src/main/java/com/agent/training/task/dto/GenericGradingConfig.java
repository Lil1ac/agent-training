package com.agent.training.task.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 隐藏用例和发布时锁定的信息仅供判题后端。学生任务响应只包含启用状态。 */
public record GenericGradingConfig(int schemaVersion, boolean enabled, UUID datasetId, UUID judgeModelId, List<Case> cases,
                                   String datasetRevision, String judgeProvider, String judgeModel, Long judgeModelRevision) {
    public static GenericGradingConfig disabled() {
        return new GenericGradingConfig(1, false, null, null, List.of(), null, null, null, null);
    }

    public record Case(String name, Map<String, String> inputs, List<Check> checks) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Check(String id, String label, CheckType type, String output, String path, OutputFormat outputFormat,
                        ValueType valueType, JsonNode expected, List<JsonNode> values, String criterion,
                        String retrievalNodeId, String citation, String referenceText) {}

    public enum CheckType { FIELD_TYPE, EQUALS, IN_SET, CONTAINS, RETRIEVED, CITATION, SEMANTIC }

    public enum OutputFormat { TEXT, JSON }

    public enum ValueType { STRING, NUMBER, BOOLEAN, ARRAY, OBJECT, STRING_ARRAY }
}
