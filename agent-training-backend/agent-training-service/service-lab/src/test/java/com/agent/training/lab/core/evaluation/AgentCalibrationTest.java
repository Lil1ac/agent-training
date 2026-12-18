package com.agent.training.lab.core.evaluation;

import com.agent.training.workflow.client.NodeRuntimeClient.OutputContract;
import com.agent.training.common.workflow.plan.TrajectorySpec;
import com.agent.training.lab.common.runtime.NodeCapabilities;
import com.agent.training.lab.common.runtime.student.AgentEvidence;
import com.agent.training.lab.common.runtime.student.StudentWorkflowEngine;
import com.agent.training.model.client.PlatformModelClient;
import com.agent.training.model.dto.PlatformModelBinding;
import com.agent.training.task.dto.GenericGradingConfig;
import com.agent.training.workflow.client.NodeRuntimeClient.Workload;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.core.io.ClassPathResource;

import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

/** 脚本化的只有学生模型选择。工具参数校验、观察、过程评分均经过正式代码。 */
class AgentCalibrationTest {
    @ParameterizedTest
    @CsvSource({"agent-cases,agent-case-evidence,24", "agent-holdout,agent-holdout-evidence,12"})
    void verifyFrozenPathsAndExportForPairedScoring(String resource, String target, int count) throws Exception {
        var json = new ObjectMapper();
        var models = mock(PlatformModelClient.class);
        var calls = mock(NodeCapabilities.class);
        when(models.resolveChat("p", "sample")).thenReturn(
                new PlatformModelBinding(UUID.randomUUID(), "llm", "p", "sample", 1L));
        var actions = new ArrayDeque<String>();
        when(calls.complete(any(), any(), any(), any(), eq(Workload.GRADING), eq(OutputContract.OBJECT))).thenAnswer(invocation ->
                new NodeCapabilities.Completion(actions.remove(), null, null));
        var bytes = new ClassPathResource(resource + ".json").getContentAsByteArray();
        var report = json.createObjectNode().put("schema", 1)
                .put("fixtureSHA256", HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)));
        var items = report.putArray("items");
        var actor = UUID.randomUUID();
        try (var engine = new StudentWorkflowEngine(json, models, null, null, calls)) {
            for (var family : json.readTree(bytes)) {
                Map<String, Object> graph = json.readValue("""
                        {"nodes":[
                          {"id":"s","data":{"type":"start","variables":[{"variable":"q","type":"paragraph"}]}},
                          {"id":"agent","data":{"type":"agent","model":{"provider":"p","name":"sample","mode":"chat"},
                            "instruction":"按要求使用工具","query":"{{#s.q#}}","max_steps":4,
                            "tools":["math.calculate","text.trim","text.length","text.join","text.split"]}},
                          {"id":"z","data":{"type":"end","outputs":[{"variable":"answer","value_selector":["agent","text"]}]}}],
                         "edges":[{"source":"s","target":"agent"},{"source":"agent","target":"z"}]}
                        """, new TypeReference<>() {});
                var expected = json.createObjectNode().put("agentId", "agent").set("paths", family.get("paths"));
                var spec = TrajectorySpec.parse("answer", expected);
                var rule = new GenericGradingConfig.Check("tool", "核对过程", GenericGradingConfig.CheckType.TRAJECTORY,
                        "answer", null, GenericGradingConfig.OutputFormat.TEXT, null, expected, null,
                        null, null, null, null);
                var inputs = Map.of("q", family.path("question").asText());
                var rules = Map.of("agent", spec);
                GenericEvaluationGraph.prepare(graph, null, inputs, json, rules);
                var prepared = engine.prepare(actor, graph, inputs);
                for (JsonNode sample : family.path("cases")) {
                    for (var call : sample.path("actions")) {
                        actions.add(json.createObjectNode().put("type", "tool").put("name", call.path("tool").asText())
                                .set("arguments", call.get("arguments")).toString());
                    }
                    actions.add(json.createObjectNode().put("type", "final").put("text", sample.path("answer").asText()).toString());
                    String id = sample.path("id").asText();
                    var result = engine.executeGrading(actor, prepared, id, Duration.ofSeconds(3), rules);
                    assertThat(result.output("z")).as(id).isNotNull();
                    var answer = result.output("z").path("answer");
                    assertThat(answer).isEqualTo(sample.get("answer"));
                    var evidence = AgentEvidence.from(result, "agent");
                    var checked = TrajectoryJudge.assess(rule, spec, evidence, answer);
                    assertThat(checked.status().name()).as(id)
                            .isEqualTo(sample.path("processCorrect").asBoolean() ? "PASSED" : "FAILED");
                    assertThat(actions).isEmpty();
                    var item = items.addObject().put("id", id).put("processVerdict", checked.status().name());
                    item.set("calls", json.valueToTree(evidence.calls()));
                }
            }
        }
        assertThat(items.size()).isEqualTo(count);
        json.writerWithDefaultPrettyPrinter().writeValue(Path.of("target", target + ".json").toFile(), report);
    }
}
