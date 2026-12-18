package com.agent.training.task.service;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.workflow.plan.GradingPlan;
import com.agent.training.model.dto.PlatformModelBinding;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PracticeComplexWorkflowTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private final PlatformModelBinding model = new PlatformModelBinding(UUID.randomUUID(), "llm", "platform", "model");

    private ObjectNode task(String spec) throws Exception {
        var task = mapper.createObjectNode().put("name", "练习").put("mode", "workflow").put("schemaVersion", 1);
        new PracticeAiWorkflow().build(task, mapper.readTree(spec), model);
        return new TaskConfigImportService(mapper, null, null).preview(task).draft();
    }

    @Test
    void containersUseACompiledBodyAndKeepTheSolutionOutOfStudentInstructions() throws Exception {
        for (var spec : new String[]{
                "{\"kind\":\"iteration\",\"instruction\":\"只输出情感极性\",\"limit\":4}",
                "{\"kind\":\"loop\",\"limit\":5}",
                "{\"kind\":\"loop\",\"instruction\":\"精简内容\",\"limit\":2}"}) {
            var t = task(spec);
            assertThat(t.path("templateGraph").toString()).doesNotContain("只输出情感极性", "精简内容");
            for (var name : new String[]{"answerGraph", "templateGraph"}) {
                var plan = GradingPlan.compile(t.get(name), null).plan();
                assertThat(plan.allSteps()).hasSizeGreaterThanOrEqualTo(5);
                assertThat(plan.outputNames()).containsExactly("answer");
            }
        }
    }

    @Test
    void fixedRoundsUseAnExplicitExitConditionAndUpdateTheCounter() throws Exception {
        var t = task("{\"kind\":\"loop\",\"instruction\":\"精简内容\",\"limit\":2}");
        var body = t.at("/answerGraph/graph/nodes");
        var nodes = new java.util.HashMap<String, com.fasterxml.jackson.databind.JsonNode>();
        body.forEach(node -> nodes.put(node.path("id").asText(), node.path("data")));
        assertThat(nodes.get("review").at("/break_conditions/0/value").asInt()).isEqualTo(2);
        assertThat(nodes.get("review").at("/loop_variables/1/value").asInt(-1)).isZero();
        assertThat(nodes.get("write").at("/items/1/operation").asText()).isEqualTo("+=");
        assertThat(nodes.get("write").at("/items/1/value").asInt()).isEqualTo(1);
    }

    @Test
    void retrievalUsesOnlyTheTeachersDatasetAndActuallyEntersThePrompt() throws Exception {
        var t = task("{\"kind\":\"knowledge\",\"instruction\":\"按资料回答\"}");
        var id = UUID.randomUUID();
        var graph = t.path("answerGraph");
        assertThat(graph.toString()).doesNotContain("dataset_id");
        ((ObjectNode) graph.at("/graph/nodes/1/data")).put("dataset_id", id.toString());
        assertThat(GradingPlan.compile(graph, id).knowledgeQuestion()).isEqualTo("search");
        assertThatThrownBy(() -> task("{\"kind\":\"knowledge\",\"datasetId\":\"any\",\"instruction\":\"测试\"}"))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void multipleNamedInputsFlowThroughSeveralStepsAndAreCheckedIndividually() throws Exception {
        var spec = """
                {"kind":"pipeline","inputs":["name","city"],"steps":[
                  {"as":"clean","kind":"tool","tool":"text.trim","from":["name"]},
                  {"as":"message","kind":"template","template":"您好 {{clean}}，欢迎到{{city}}","from":["clean","city"]}],
                 "outputs":{"user":"clean","greeting":"message"}}
                """;
        var t = task(spec);
        assertThat(t.path("templateGraph").toString()).doesNotContain("您好");
        var plan = GradingPlan.compile(t.path("answerGraph"), null).plan();
        assertThat(plan.outputNames()).containsExactlyInAnyOrder("user", "greeting");
        var source = mapper.readTree("""
                {"inputFormat":"姓名与城市","outputFormat":"称呼与问候","cases":[
                  {"name":"北京","public":true,"mode":"outputs","inputs":{"name":" 甲","city":"北京"},
                   "expected":{"user":"甲","greeting":"您好 甲，欢迎到北京"}},
                  {"name":"杭州","public":false,"mode":"outputs","inputs":{"name":"乙 ","city":"杭州"},
                   "expected":{"user":"乙","greeting":"您好 乙，欢迎到杭州"}}]}
                """);
        ((ObjectNode) source).set("workflow", mapper.readTree(spec));
        var config = new PracticeAiGrading().build(source, "T01", model.id());
        for (var item : config.path("cases")) {
            plan.bind(item.get("inputs"));
            assertThat(item.path("checks").findValuesAsText("output")).containsExactlyInAnyOrder("user", "greeting");
        }
        ((ObjectNode) source.at("/cases/0/expected")).remove("user");
        assertThatThrownBy(() -> new PracticeAiGrading().build(source, "T01", model.id())).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> task(spec.replace("[\"name\"]", "[\"message\"]"))).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> task(spec.replace("{{clean}}", "{{#start.name#}}"))).isInstanceOf(BusinessException.class);
    }
}
