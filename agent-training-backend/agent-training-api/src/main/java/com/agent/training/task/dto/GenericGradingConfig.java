package com.agent.training.task.dto;

import com.agent.training.common.workflow.plan.TrajectorySpec;
import com.agent.training.common.workflow.plan.PracticeScenario;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 私有用例和发布时锁定的信息仅供判题后端。学生题面单独投影。 */
public record GenericGradingConfig(int schemaVersion, boolean enabled, UUID datasetId, UUID judgeModelId, List<Case> cases,
                                   String datasetRevision, String judgeProvider, String judgeModel, Long judgeModelRevision,
                                   @JsonInclude(JsonInclude.Include.NON_NULL) PracticeProblem.Settings practice) {
    public GenericGradingConfig(int schemaVersion, boolean enabled, UUID datasetId, UUID judgeModelId, List<Case> cases,
                                String datasetRevision, String judgeProvider, String judgeModel, Long judgeModelRevision) {
        this(schemaVersion, enabled, datasetId, judgeModelId, cases, datasetRevision, judgeProvider, judgeModel,
                judgeModelRevision, null);
    }

    public static GenericGradingConfig disabled() {
        return new GenericGradingConfig(1, false, null, null, List.of(), null, null, null, null);
    }

    /** 先前轮次也用学生图真实作答。可选验收文本只在私有判题配置里出现。 */
    public record Turn(String question, String expected) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Case(String name, Map<String, String> inputs, List<Check> checks,
                       String sample, Integer weight, String action, Integer exactTools, PracticeScenario scenario,
                       List<Turn> dialogue) {
        public Case(String name, Map<String, String> inputs, List<Check> checks, String sample,
                    Integer weight, String action, Integer exactTools, PracticeScenario scenario) {
            this(name, inputs, checks, sample, weight, action, exactTools, scenario, null);
        }
        public Case(String name, Map<String, String> inputs, List<Check> checks, String sample,
                    Integer weight, String action, Integer exactTools) {
            this(name, inputs, checks, sample, weight, action, exactTools, null);
        }

        public Case(String name, Map<String, String> inputs, List<Check> checks) {
            this(name, inputs, checks, null, null, null, null);
        }

        public int points() { return weight == null ? 1 : weight; }

        public Map<String, TrajectorySpec> trajectories() {
            var result = new java.util.LinkedHashMap<String, TrajectorySpec>();
            for (Check check : checks) {
                if (check.type() != CheckType.TRAJECTORY) continue;
                var spec = TrajectorySpec.parse(check.output(), check.expected());
                if (result.putIfAbsent(spec.agentId(), spec) != null) {
                    throw new IllegalArgumentException("每个用例内同一 Agent 只能有一条过程规则，请合并可替代路径");
                }
            }
            return Map.copyOf(result);
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Check(String id, String label, CheckType type, String output, String path, OutputFormat outputFormat,
                        ValueType valueType, JsonNode expected, List<JsonNode> values, String criterion,
                        String retrievalNodeId, String citation, String referenceText) {}

    public enum CheckType { FIELD_TYPE, EQUALS, JSON_EQUALS, IN_SET, CONTAINS, EXCLUDES, RETRIEVED, CITATION, SEMANTIC, TRAJECTORY, LIVE_RESULT }

    public enum OutputFormat { TEXT, JSON }

    public enum ValueType { STRING, NUMBER, BOOLEAN, ARRAY, OBJECT, STRING_ARRAY }
}
