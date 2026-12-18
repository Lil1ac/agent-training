package com.agent.training.task.service;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.workflow.plan.Conditions;
import com.agent.training.common.workflow.plan.GradingPlan;
import com.agent.training.common.workflow.plan.ToolCatalog;
import com.agent.training.common.workflow.plan.WorkflowPlan;
import com.agent.training.model.dto.PlatformModelBinding;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PracticeAiWorkflowTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private final PracticeAiWorkflow workflow = new PracticeAiWorkflow();
    private final TaskConfigImportService imports = new TaskConfigImportService(mapper, null, null);
    private final PlatformModelBinding model = new PlatformModelBinding(UUID.randomUUID(), "llm", "platform", "test-chat");

    private WorkflowPlan compile(String spec, String privateText) throws Exception {
        var task = mapper.createObjectNode().put("name", "测试题").put("mode", "workflow").put("schemaVersion", 1);
        workflow.build(task, mapper.readTree(spec), model);
        var draft = imports.preview(task).draft();
        var starter = draft.path("templateGraph");
        assertThat(starter.toString()).doesNotContain(privateText);
        var plan = GradingPlan.compile(draft.path("answerGraph"), null).plan();
        var startPlan = GradingPlan.compile(starter, null).plan();
        assertThat(startPlan.steps().get(0).operation()).isEqualTo(plan.steps().get(0).operation());
        for (var graph : new WorkflowPlan[]{plan, startPlan}) {
            assertThat(graph.outputNames()).containsExactly("answer");
            graph.bind(mapper.createObjectNode().put("question", "测".repeat(4000)));
            assertThatThrownBy(() -> graph.bind(mapper.createObjectNode().put("question", "测".repeat(4001))))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> graph.bind(mapper.createObjectNode())).isInstanceOf(IllegalArgumentException.class);
        }
        return plan;
    }

    @Test
    void modelNodesBindTheSelectedPlatformModelAndKeepTheQuestionInTheUserMessage() throws Exception {
        var llm = compile("""
                {"kind":"llm","instruction":"只返回类别标签"}
                """, "只返回类别标签");
        var agent = compile("""
                {"kind":"agent","instruction":"先查天气再查时间","tools":["travel.weather","travel.hours"]}
                """, "先查天气再查时间");
        var op = (WorkflowPlan.Agent) agent.steps().get(1).operation();
        assertThat(op.tools()).containsExactly("travel.weather", "travel.hours");
        assertThat(op.maxSteps()).isEqualTo(4);
        for (var chat : new WorkflowPlan.Chat[]{(WorkflowPlan.Chat) llm.steps().get(1).operation(), op.chat()}) {
            assertThat(chat.provider()).isEqualTo(model.provider());
            assertThat(chat.model()).isEqualTo(model.model());
            assertThat(chat.prompts().get(1).role()).isEqualTo("user");
            assertThat(chat.prompts().get(1).body().render(input("{{#end.answer#}}"))).isEqualTo("{{#end.answer#}}");
        }
    }

    @Test
    void localToolAndTemplateBindTheInputOnceAndNeverInterpretItAsCode() throws Exception {
        var tool = compile("""
                {"kind":"tool","tool":"library.stock"}
                """, "library.stock");
        var call = (ToolCatalog.Call) tool.steps().get(1).operation();
        assertThat(call.invoke(input("《活着》")).path("text").asText()).contains("3本");
        var template = compile("""
                {"kind":"template","template":" 前缀 {{text}}。 "}
                """, "前缀");
        var render = (WorkflowPlan.Template) template.steps().get(1).operation();
        assertThat(render.body().render(input("{{text}}"))).isEqualTo(" 前缀 {{text}}。 ");
    }

    @Test
    void maximumBranchPlanUsesFirstMatchingGroupAndExplicitFallback() throws Exception {
        var plan = compile("""
                {"kind":"branch","branches":[{"keywords":["退款","退货"],"answer":"退款组"},
                 {"keywords":["物流"],"answer":"物流组"},{"keywords":["发票"],"answer":"财务"},
                 {"keywords":["地址"],"answer":"配送"},{"keywords":["客服"],"answer":"客服组"}],"fallback":"转人工"}
                """, "退款");
        assertThat(plan.steps()).hasSize(10);
        var choice = (Conditions.Choice) plan.steps().get(1).operation();
        assertThat(choice.select(input("退货的物流"))).isEqualTo("true");
        assertThat(choice.select(input("查物流"))).isEqualTo("case1");
        assertThat(choice.select(input("咨询"))).isEqualTo("false");
    }

    @Test
    void invalidInstructionsToolsGraphFieldsAndAmbiguousRoutesAreRejectedBeforeDraftCreation() {
        for (var spec : new String[]{
                "{}", "{\"kind\":\"http-request\"}",
                "{\"kind\":\"tool\",\"tool\":\"mcp.books\"}",
                "{\"kind\":\"tool\",\"tool\":\"math.calculate\"}",
                "{\"kind\":\"llm\",\"instruction\":\"分类\",\"model\":{\"name\":\"other\"}}",
                "{\"kind\":\"llm\",\"instruction\":\"{{#start.question#}}\"}",
                "{\"kind\":\"llm\",\"instruction\":\"Bearer example1234567890\"}",
                "{\"kind\":\"agent\",\"instruction\":\"查书\",\"tools\":[\"mcp.books\"]}",
                "{\"kind\":\"agent\",\"instruction\":\"查书\",\"tools\":[\"library.stock\",\"library.stock\"]}",
                "{\"kind\":\"template\",\"template\":\"{{text}} {{other}}\"}",
                "{\"kind\":\"template\",\"template\":\"常量\"}",
                "{\"kind\":\"branch\",\"branches\":[{\"keywords\":[\"甲\",\"甲\"],\"answer\":\"A\"}],\"fallback\":\"B\"}"
        }) {
            var task = mapper.createObjectNode();
            assertThatThrownBy(() -> workflow.build(task, mapper.readTree(spec), model)).as(spec)
                    .isInstanceOf(BusinessException.class);
            assertThat(task.isEmpty()).isTrue();
        }
    }

    private Map<String, JsonNode> input(String question) {
        return Map.of("start", mapper.createObjectNode().put("question", question));
    }
}
