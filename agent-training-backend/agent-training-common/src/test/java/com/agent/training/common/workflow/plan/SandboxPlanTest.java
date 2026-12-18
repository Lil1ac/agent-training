package com.agent.training.common.workflow.plan;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.*;

class SandboxPlanTest {
    private final ObjectMapper json = new ObjectMapper();

    private ObjectNode graph() throws Exception {
        return (ObjectNode) json.readTree("""
                {"flowVersion":"training.flow/1","nodes":[
                {"id":"s","data":{"type":"start","variables":[{"variable":"x","type":"number","required":true}]}},
                {"id":"py","data":{"type":"code","language":"python3","code":"def main(inputs): pass",
                  "variables":[{"variable":"n","value_selector":["s","x"]}],
                  "outputs":[{"name":"scores","type":"array[number]"},{"name":"ok","type":"boolean"}]}},
                {"id":"e","data":{"type":"end","outputs":[{"variable":"answer","value_selector":["py","scores"]}]}}],
                "edges":[{"source":"s","target":"py"},{"source":"py","target":"e"}]}
                """);
    }

    @Test
    void validatesBothSidesAndRejectsImplicitConversions() throws Exception {
        var step = WorkflowCompiler.compile(graph()).steps().get(1);
        var code = (SandboxCode) step.operation();
        assertThat(code.inputs(Map.of("s", json.readTree("{\"x\":7}"))).path("n").intValue()).isEqualTo(7);
        assertThat(code.validate(json.readTree("{\"scores\":[2,3],\"ok\":true}")).size()).isEqualTo(2);
        for (String body : new String[]{"{}", "{\"scores\":[\"2\"],\"ok\":true}", "{\"scores\":[],\"ok\":\"true\"}",
                "{\"scores\":null,\"ok\":false}", "{\"scores\":[1e100],\"ok\":true}",
                "{\"scores\":[],\"ok\":true,\"extra\":1}"}) {
            JsonNode value = json.readTree(body);
            assertThatThrownBy(() -> code.validate(value)).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void onlyTheDeploymentChoosesTheRunner() throws Exception {
        for (String field : new String[]{"language", "image", "url", "token", "timeout", "code_language"}) {
            var graph = graph();
            ((ObjectNode) graph.at("/nodes/1/data")).put(field, "other");
            assertThatThrownBy(() -> WorkflowCompiler.compile(graph)).isInstanceOf(IllegalArgumentException.class);
        }
        var graph = graph();
        ((ObjectNode) graph.at("/nodes/1/data/outputs/0")).put("name", "__proto__");
        assertThatThrownBy(() -> WorkflowCompiler.compile(graph)).isInstanceOf(IllegalArgumentException.class);
    }
}
