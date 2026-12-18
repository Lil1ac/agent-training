package com.agent.training.lab.core.evaluation;

import com.agent.training.common.workflow.plan.TrajectorySpec;
import com.agent.training.common.workflow.plan.GradingPlan;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** 按正式运行的编译结果检查整张图，包括条件分支与容器子图。 */
final class GenericEvaluationGraph {
    record Prepared(Map<String, Object> graph, Set<String> retrievalIds, Set<String> availableOutputs) {}

    private GenericEvaluationGraph() {}
    /** 允许并行汇合，保留正式题目的节点上限、文本输入和单一资料来源约束。 */
    static Prepared prepare(Map<String, Object> graph, UUID corpus, Map<String, String> inputs, ObjectMapper mapper) {
        return prepare(graph, corpus, inputs, mapper, Map.of());
    }

    static Prepared prepare(Map<String, Object> graph, UUID corpus, Map<String, String> inputs, ObjectMapper mapper,
                            Map<String, TrajectorySpec> trajectories) {
        var grading = GradingPlan.compile(mapper.valueToTree(graph), corpus, trajectories, false);
        grading.plan().bind(mapper.valueToTree(inputs));
        return new Prepared(graph, grading.retrievalIds(), grading.plan().outputNames());
    }
}
