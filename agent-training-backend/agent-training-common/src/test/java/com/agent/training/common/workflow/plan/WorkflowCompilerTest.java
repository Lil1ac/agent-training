package com.agent.training.common.workflow.plan;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.*;

class WorkflowCompilerTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private static final String GRAPH = """
            {"nodes":[
             {"id":"s","data":{"type":"start","variables":[{"variable":"q","type":"paragraph","required":true},
                {"variable":"n","type":"number","default":3}]}},
             {"id":"a","data":{"type":"template-transform","variables":[{"variable":"x","value_selector":["s","q"]}],"template":"A{{ x }}"}},
             {"id":"b","data":{"type":"template-transform","variables":[{"variable":"x","value_selector":["s","n"]}],"template":"B{{ x }}"}},
             {"id":"chat","data":{"type":"llm","model":{"name":"model","provider":"p","mode":"chat"},
                "prompt_template":[{"role":"user","text":"{{#b.output#}}/{{#a.output#}}/{{#s.q#}}"}]}},
             {"id":"z","data":{"type":"end","outputs":[{"variable":"answer","value_selector":["chat","text"]}]}}],
             "edges":[{"source":"s","target":"a"},{"source":"s","target":"b"},
              {"source":"a","target":"chat"},{"source":"b","target":"chat"},{"source":"chat","target":"z"}]}
            """;

    private WorkflowPlan compile(String graph) throws Exception {
        return WorkflowCompiler.compile(mapper.readTree(graph));
    }

    @Test
    void validatesEntireGraphAndMakesNonAdjacentReferencesExplicit() throws Exception {
        var plan = compile("{\"flowVersion\":\"training.flow/1\",\"graph\":" + GRAPH + "}");
        assertThatThrownBy(() -> compile("{\"workflow\":{\"graph\":" + GRAPH + "}}"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(plan.steps()).extracting(WorkflowPlan.Step::id).containsExactly("s", "a", "b", "chat", "z");
        assertThat(plan.steps().get(3).dependencies()).containsExactly("a", "b", "s");
        var start = plan.bind(mapper.readTree("{\"q\":\"{{#b.output#}}\"}"));
        assertThat(start.get("n").isNumber()).isTrue();
        var message = ((WorkflowPlan.Chat) plan.steps().get(3).operation()).prompts().get(0);
        assertThat(message.body().render(Map.of("s", start, "b", mapper.readTree("{\"output\":\"B\"}"),
                "a", mapper.readTree("{\"output\":\"A\"}")))).isEqualTo("B/A/{{#b.output#}}");
        assertThatThrownBy(() -> plan.bind(mapper.createObjectNode())).hasMessageContaining("q");
        assertThatThrownBy(() -> plan.bind(mapper.readTree("{\"q\":\"a\",\"n\":false}"))).hasMessageContaining("n");
        assertThatThrownBy(() -> plan.bind(mapper.readTree("{\"q\":\"a\",\"other\":1}"))).hasMessageContaining("输入");
    }

    @Test
    void graphNodesHaveOneOwnerAndOneType() throws Exception {
        for (var key : java.util.List.of("type", "parentNode", "owner", "positionAbsolute", "unchecked")) {
            var root = mapper.readTree(GRAPH);
            ((com.fasterxml.jackson.databind.node.ObjectNode) root.at("/nodes/1")).put(key, "conflict");
            assertThatThrownBy(() -> WorkflowCompiler.validateTemplate(root)).hasMessageContaining(key);
            assertThatThrownBy(() -> WorkflowCompiler.compile(root)).hasMessageContaining(key);
        }
    }

    @Test
    void publicationAndExecutionRejectUnknownGraphFieldsAndMultipleDefinitions() throws Exception {
        for (String definition : new String[] {
                "{\"graph\":" + GRAPH + ",\"unknownSettings\":[{\"name\":\"key\"}]}",
                "{\"workflow\":{\"graph\":" + GRAPH + ",\"unknownInputs\":[{}]}}",
                "{\"workflow\":{\"nodes\":[],\"graph\":" + GRAPH + "}}"
        }) {
            var root = mapper.readTree(definition);
            assertThatThrownBy(() -> WorkflowCompiler.validateTemplate(root)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> WorkflowCompiler.compile(root)).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void restoredNumbersRenderAsOrdinaryDecimalTextAndKeepPrecision() throws Exception {
        var plan = compile(GRAPH);
        var template = ((WorkflowPlan.Template) plan.steps().get(2).operation()).body();
        for (var value : new String[] { "1000", "0.00000008", "1.234567890123456789" }) {
            var start = plan.bind(mapper.valueToTree(Map.of("q", "原文", "n", value)));
            assertThat(template.render(Map.of("s", start))).isEqualTo("B" + value);
        }
    }

    @Test
    void rejectsCyclesSiblingsIslandsFilesAndUnknownSemanticsBeforeRunning() {
        for (String bad : new String[] {
                GRAPH.replace("[\"s\",\"n\"]", "[\"a\",\"output\"]"),
                GRAPH.replace("{{#a.output#}}", "{{#a.missing#}}"),
                GRAPH.replace("{{#a.output#}}", "{{#env.secret#}}"),
                GRAPH.replace("A{{ x }}", "{% if x %}"),
                GRAPH.replace("\"type\":\"number\"", "\"type\":\"file\""),
                GRAPH.replace("\"llm\"", "\"code\""),
                GRAPH.replace("\"target\":\"a\"", "\"target\":\"b\""),
                GRAPH.replace("\"target\":\"a\"", "\"target\":\"s\""),
                GRAPH.replace("\"source\":\"b\"", "\"source\":\"s\""),
                GRAPH.replace("\"source\":\"a\"", "\"source\":\"a\",\"sourceHandle\":\"false\""),
                GRAPH.replace("\"type\":\"llm\"", "\"type\":\"llm\",\"vision\":{\"enabled\":true}"),
                GRAPH.replace("\"mode\":\"chat\"", "\"mode\":\"chat\",\"completion_params\":{\"max_tokens\":100000}"),
                GRAPH.replace("\"variable\":\"answer\"", "\"variable\":\"answer\",\"value_type\":\"number\""),
                GRAPH.replace("\"edges\":[", "\"edges\":[{\"source\":\"chat\",\"target\":\"a\"},")
        }) {
            assertThatThrownBy(() -> compile(bad)).as(bad).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void parsesBoundedKnowledgeContextAndForbidsIncompleteOrAmbiguousResources() throws Exception {
        String graph = GRAPH.replace("\"type\":\"template-transform\",\"variables\":[{\"variable\":\"x\",\"value_selector\":[\"s\",\"q\"]}],\"template\":\"A{{ x }}\"",
                """
                "type":"knowledge-retrieval","query_variable_selector":["s","q"],
                "dataset_id":"bcb01ca4-d408-4eef-a0f5-1a9d042fa225","retrieval":{"top_k":3,"reranking_enable":false}
                """).replace("\"type\":\"llm\"", "\"type\":\"llm\",\"context\":{\"enabled\":true,\"variable_selector\":[\"a\",\"result\"]}")
                .replace("{{#a.output#}}", "{{#context#}}");
        assertThat(compile(graph).steps().get(1).operation()).isInstanceOf(WorkflowPlan.Retrieval.class);
        var hybrid = graph.replace("\"reranking_enable\":false", """
                "search_method":"hybrid_search","reranking_enable":true,
                "reranking_model":{"id":"89012822-df27-4eed-9bd0-dd2b9ae35732"}
                """);
        var retrieval = (WorkflowPlan.Retrieval) compile(hybrid).steps().get(1).operation();
        assertThat(retrieval.method()).isEqualTo("HYBRID");
        assertThat(retrieval.reranker().toString()).isEqualTo("89012822-df27-4eed-9bd0-dd2b9ae35732");
        assertThatThrownBy(() -> compile(hybrid.replace("hybrid_search", "untrusted"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> compile(graph.replace("\"top_k\":3", "\"top_k\":0"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> compile(graph.replace("\"reranking_enable\":false", "\"reranking_enable\":true")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> compile(graph.replace("\"a\",\"result\"", "\"s\",\"q\""))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> compile(graph.replace("{{#context#}}", "ignored"))).isInstanceOf(IllegalArgumentException.class);
    }
}
