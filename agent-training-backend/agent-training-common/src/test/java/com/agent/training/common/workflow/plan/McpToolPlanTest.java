package com.agent.training.common.workflow.plan;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.*;

class McpToolPlanTest {
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void infersOnlyPortableFieldsAndDefersRegistrationToLab() throws Exception {
        var graph = json.readTree("""
                {"nodes":[{"id":"s","data":{"type":"start","variables":[{"variable":"text","type":"paragraph"}]}},
                 {"id":"t","data":{"type":"tool","tool":"mcp.catalog",
                    "arguments":{"keyword":{"ref":["s","text"]},"limit":3,"full":false}}},
                 {"id":"e","data":{"type":"end","outputs":[{"variable":"result","value_selector":["t","text"]}]}}],
                 "edges":[{"source":"s","target":"t"},{"source":"t","target":"e"}]}
                """);
        var call = (ToolCatalog.Call) WorkflowCompiler.compile(graph).steps().get(1).operation();
        assertThat(call.tool().inputs()).isEqualTo(Map.of("keyword", WorkflowPlan.Kind.TEXT, "limit", WorkflowPlan.Kind.NUMBER,
                "full", WorkflowPlan.Kind.BOOLEAN));
        assertThat(call.tool().outputs()).isEqualTo(Map.of("text", WorkflowPlan.Kind.TEXT));
        for (String key : new String[]{"token", "url", "method", "headers", "provider_id"}) {
            var copy = graph.deepCopy();
            ((ObjectNode) copy.at("/nodes/1/data")).put(key, "unsafe");
            assertThatThrownBy(() -> WorkflowCompiler.compile(copy)).isInstanceOf(IllegalArgumentException.class);
        }
        ((ObjectNode) graph.at("/nodes/1/data/arguments")).putArray("ignored");
        assertThatThrownBy(() -> WorkflowCompiler.compile(graph)).isInstanceOf(IllegalArgumentException.class);
    }
}
