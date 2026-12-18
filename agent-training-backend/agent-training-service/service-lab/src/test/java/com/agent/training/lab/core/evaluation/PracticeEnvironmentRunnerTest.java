package com.agent.training.lab.core.evaluation;

import com.agent.training.common.workflow.plan.PracticeScenario;
import com.agent.training.lab.common.runtime.student.StudentWorkflowEngine;
import com.agent.training.lab.core.validation.WorkflowResourceAuthorization;
import com.agent.training.task.dto.GenericGradingConfig;
import com.agent.training.task.dto.PracticeProblem;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.TextNode;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class PracticeEnvironmentRunnerTest {
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void roomMustActuallyBeBookedEvenWhenTheOutputIsExactlyRight() throws Exception {
        var scene = new PracticeScenario("room", "A101", List.of(new PracticeScenario.Row("A101", "空闲", null, null)), null, false);
        var rule = new GenericGradingConfig.Check("answer", "结果", GenericGradingConfig.CheckType.EQUALS,
                "answer", null, GenericGradingConfig.OutputFormat.TEXT, null, TextNode.valueOf("预约成功"), null, null, null, null, null);
        var test = new GenericGradingConfig.Case("预约", Map.of("question", "A101"), List.of(rule),
                "预约成功", null, null, null, scene);
        var settings = new PracticeProblem.Settings("A1101", "时段", "结果", List.of(), null, null, null, null, null);
        var config = new GenericGradingConfig(1, true, null, null, List.of(test), null, null, null, null, settings);
        var graph = """
                {"nodes":[
                  {"id":"s","data":{"type":"start","variables":[{"variable":"question","type":"paragraph","required":true}]}},
                  {"id":"t","data":{"type":"tool","tool":"room.book","arguments":{"text":"A101"}}},
                  {"id":"z","data":{"type":"end","outputs":[{"variable":"answer","value_selector":["t","text"]}]}}],
                 "edges":[{"source":"s","target":"t"},{"source":"t","target":"z"}]}
                """;
        try (var student = new StudentWorkflowEngine(json, null, null, null, null)) {
            var runner = new GenericEvaluationRunner(null, mock(WorkflowResourceAuthorization.class),
                    new KnowledgeQaEngine(json, student, null), null, json);
            var actor = UUID.randomUUID();
            var task = UUID.randomUUID();
            for (int i = 0; i < 2; i++) {
                var real = runner.preview(json.readValue(graph, new TypeReference<>() {}), config, actor, task);
                assertThat(real.status()).as(real.toString()).isEqualTo(MeetingNotesEvaluation.Status.PASSED);
            }
            String fake = graph.replace("room.book", "text.trim").replace("A101", "预约成功");
            var result = runner.preview(json.readValue(fake, new TypeReference<>() {}), config, actor, task);
            assertThat(result.output()).isEqualTo("预约成功");
            assertThat(result.status()).isEqualTo(MeetingNotesEvaluation.Status.FAILED);
            assertThat(result.checks()).filteredOn(c -> c.status() == MeetingNotesEvaluation.Status.FAILED)
                    .extracting(MeetingNotesEvaluation.Check::code).containsExactly("OJ:state");
        }
    }
}
