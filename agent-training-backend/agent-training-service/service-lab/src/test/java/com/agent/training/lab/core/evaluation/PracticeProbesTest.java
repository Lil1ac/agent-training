package com.agent.training.lab.core.evaluation;

import com.agent.training.common.workflow.plan.PracticeScenario;
import com.agent.training.lab.common.runtime.student.StudentWorkflowEngine;
import com.agent.training.lab.core.validation.WorkflowResourceAuthorization;
import com.agent.training.task.dto.GenericGradingConfig;
import com.agent.training.task.dto.PracticeProblem;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.TextNode;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class PracticeProbesTest {
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void aConstantProgramMustProduceEveryNamedOutputAndSignalWeakCases() throws Exception {
        var limits = new PracticeProblem.Settings("C101", "姓名", "两个字段", List.of(), null, null, null, null, null);
        var expected = "{\"user\":\"甲\",\"city\":\"杭州\"}";
        var checks = List.of("user", "city").stream().map(field -> new GenericGradingConfig.Check(field, field,
                GenericGradingConfig.CheckType.EQUALS, field, null, GenericGradingConfig.OutputFormat.TEXT,
                null, TextNode.valueOf("user".equals(field) ? "甲" : "杭州"), null, null, null, null, null)).toList();
        var sample = new GenericGradingConfig.Case("公开", Map.of("name", "甲 ", "place", "杭州"), checks, expected, null, null, null);
        var hidden = new GenericGradingConfig.Case("隐藏", Map.of("name", "甲", "place", "杭州 "), checks, null, null, null, null);
        var config = new GenericGradingConfig(1, true, null, null, List.of(sample, hidden), null, null, null, null, limits);
        try (var student = new StudentWorkflowEngine(json, null, null, null, null)) {
            var runner = new GenericEvaluationRunner(null, mock(WorkflowResourceAuthorization.class),
                    new KnowledgeQaEngine(json, student, null), null, json);
            var probes = new PracticeProbes(runner, json);
            var result = probes.test(config, 1, UUID.randomUUID(), null);
            assertThat(result).anyMatch(p -> "constant".equals(p.code()) && "PASSED".equals(p.status()));
            assertThat(result).anyMatch(p -> "memorize".equals(p.code()) && "FAILED".equals(p.status()));
        }
    }

    private GenericGradingConfig.Case sample(String target, String number, boolean visible) {
        var scene = new PracticeScenario("stock", target, List.of(
                new PracticeScenario.Row("活着", number, "二楼", null),
                new PracticeScenario.Row("边城", "1", "一楼", null)), null, true);
        var answer = new GenericGradingConfig.Check("goal", "派生答案", GenericGradingConfig.CheckType.EQUALS, "answer",
                null, GenericGradingConfig.OutputFormat.TEXT, null, TextNode.valueOf(scene.expected()), null, null, null, null, null);
        return new GenericGradingConfig.Case(target + number, Map.of("question", target), List.of(answer),
                visible ? scene.expected() : null, null, null, null, scene);
    }

    @Test
    void sameQuestionKillsIgnoringTheObservationButAnotherBookIsNeededToDetectFixedArguments() throws Exception {
        var settings = new PracticeProblem.Settings("B1200", "书名", "工具原文", List.of(), null, null, null, null, null);
        var config = new GenericGradingConfig(1, true, null, null,
                List.of(sample("活着", "3", true), sample("活着", "7", false), sample("边城", "7", false)),
                null, null, null, null, settings);
        try (var student = new StudentWorkflowEngine(json, null, null, null, null)) {
            var runner = new GenericEvaluationRunner(null, mock(WorkflowResourceAuthorization.class),
                    new KnowledgeQaEngine(json, student, null), null, json);
            var teacher = UUID.randomUUID();
            var probes = new PracticeProbes(runner, json);
            var changed = probes.test(config, 1, teacher, null);
            assertThat(changed).anyMatch(p -> "fixed-argument".equals(p.code()) && "PASSED".equals(p.status()));
            assertThat(changed).anyMatch(p -> "ignore-result".equals(p.code()) && "FAILED".equals(p.status()));
            assertThat(probes.test(config, 2, teacher, null)).allMatch(p -> "FAILED".equals(p.status()));
        }
    }
}
