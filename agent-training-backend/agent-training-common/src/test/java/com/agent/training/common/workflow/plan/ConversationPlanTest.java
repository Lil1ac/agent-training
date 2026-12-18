package com.agent.training.common.workflow.plan;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.*;

class ConversationPlanTest {
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void acceptsOnlyBoundedHistoryAndKeepsAgentWindowSeparateFromDecisionLimit() throws Exception {
        var graph = json.readTree("""
                {"nodes":[{"id":"s","data":{"type":"start"}},
                 {"id":"m","data":{"type":"llm","model":{"provider":"p","name":"m","mode":"chat"},
                  "prompt_template":[{"role":"user","text":"{{#s.query#}}"}]}},
                 {"id":"a","data":{"type":"answer","answer":"{{#m.text#}}"}}],
                 "edges":[{"source":"s","target":"m"},{"source":"m","target":"a"}]}
                """);
        var data = (com.fasterxml.jackson.databind.node.ObjectNode) graph.at("/nodes/1/data");
        var compiled = WorkflowCompiler.compileChat(graph);
        assertThat(((WorkflowPlan.Chat) compiled.steps().get(1).operation()).historyTurns()).isEqualTo(4);
        for (var value : java.util.List.of("-1", "5", "2.0", "null", "false", "\"1\"")) {
            data.set("history_turns", json.readTree(value));
            assertThatThrownBy(() -> WorkflowCompiler.compileChat(graph)).hasMessageContaining("历史");
        }
        data.put("history_turns", 0);
        compiled = WorkflowCompiler.compileChat(graph);
        assertThat(((WorkflowPlan.Chat) compiled.steps().get(1).operation()).historyTurns()).isZero();
        data.remove("prompt_template");
        data.put("type", "agent").put("instruction", "助教").put("query", "{{#s.query#}}")
                .put("history_turns", 1).put("max_steps", 3).putArray("tools").add("text.trim");
        var agent = (WorkflowPlan.Agent) WorkflowCompiler.compileChat(graph).steps().get(1).operation();
        assertThat(agent.chat().historyTurns()).isOne();
        assertThat(agent.maxSteps()).isEqualTo(3);
    }

    @Test
    void onlyChatAddsQueryWithoutChangingSavedGraph() throws Exception {
        var graph = json.readTree("""
                {"graph":{"nodes":[{"id":"start","data":{"type":"start"}},
                 {"id":"a","data":{"type":"answer","answer":"收到{{#start.query#}}"}}],
                 "edges":[{"source":"start","target":"a"}]}}
                """);
        var before = graph.deepCopy();
        var chat = WorkflowCompiler.compileChat(graph);
        assertThat(graph).isEqualTo(before);
        var inputs = chat.bind(json.readTree("{\"query\":\"问\"}"));
        var output = (WorkflowPlan.Answer) chat.steps().get(1).operation();
        assertThat(output.body().render(Map.of("start", inputs))).isEqualTo("收到问");
        assertThatThrownBy(() -> WorkflowCompiler.compile(graph)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> chat.bind(json.createObjectNode())).isInstanceOf(IllegalArgumentException.class);
        ((com.fasterxml.jackson.databind.node.ObjectNode) graph.at("/graph/nodes/0/data")).putArray("variables").addObject().put("variable", "query").put("type", "paragraph");
        assertThatThrownBy(() -> WorkflowCompiler.compileChat(graph)).hasMessageContaining("query");
    }
}
