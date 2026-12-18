package com.agent.training.task.service;

import com.agent.training.common.workflow.plan.GradingPlan;
import com.agent.training.model.dto.PlatformModelBinding;
import com.agent.training.task.dto.GenericGradingConfig;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static com.agent.training.task.dto.GenericGradingConfig.CheckType.*;
import static org.assertj.core.api.Assertions.*;

class PracticeAiExtendedTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private final PlatformModelBinding model = new PlatformModelBinding(UUID.randomUUID(), "llm", "platform", "test-chat");

    @Test
    void compressionRejectsCopyingTheNoticeOrReusingUnrelatedPublicPhrases() throws Exception {
        var plan = (ObjectNode) mapper.readTree("""
                {"workflow":{"kind":"llm"},"outputFormat":"一句话。","cases":[
                 {"mode":"words","public":true,"include":["读书会","周三"],"exclude":["北楼"],
                  "input":"注意，读书会改在周三开。","expected":"周三开读书会"},
                 {"mode":"words","public":false,"include":["观星活动","周五"],"exclude":["南楼"],
                  "input":"本次观星活动调整为周五举行，请准时参加。","expected":"周五举行观星活动"}]}
                """);
        PracticeAiRequirements.apply("压缩活动原文，按关键词检查", plan, java.util.List.of(), true);
        assertThat(plan.at("/cases/1/exclude").toString()).contains("南楼", "读书会", "本次观星活动调整为周五举行，请准时参加。");
        assertThat(plan.at("/cases/0").toString()).doesNotContain("观星活动", "周五");
        assertThat(plan.path("outputFormat").asText()).doesNotContain("读书会", "观星活动", "。。").contains("复述");
    }

    @Test
    void requestedMultilineInputPreservesEveryLineAndRejectsCollapsedCases() throws Exception {
        String goal = "多行通知正文，使用条件分支";
        assertThat(PracticeAiRequirements.profile(goal, false, true)).isEqualTo("branch_lines");
        var plan = (ObjectNode) mapper.readTree("""
                {"workflow":{"kind":"branch"},"cases":[{"mode":"text","input":["通知","请登记"]}]}
                """);
        PracticeAiRequirements.apply(goal, plan, java.util.List.of(), true);
        assertThat(plan.at("/cases/0/input").asText()).isEqualTo("通知\n请登记");
        ((ObjectNode) plan.at("/cases/0")).put("input", "通知请登记");
        assertThatThrownBy(() -> PracticeAiRequirements.apply(goal, plan, java.util.List.of(), true))
                .isInstanceOf(com.agent.training.common.exception.BusinessException.class);
    }

    @Test
    void liveWeatherQuestionAndStudentInstructionsMatchTheReceiptContract() throws Exception {
        var plan = (ObjectNode) mapper.readTree("""
                {"workflow":{"kind":"live","source":"geo"},"description":"请分两行输出坐标和预报。",
                 "outputFormat":"两行","inputFormat":"城市","cases":[
                  {"mode":"live","input":"杭州","tool":"geo.weather"},
                  {"mode":"live","input":"南京的坐标是多少？","tool":"geo.locate"}]}
                """);
        PracticeAiRequirements.apply("先定位再查明天天气", plan, java.util.List.of(), true);
        assertThat(plan.path("outputFormat").asText()).contains("天气词").doesNotContain("两行");
        assertThat(plan.path("description").asText()).contains("定位").doesNotContain("两行");
        assertThat(plan.at("/cases/0/input").asText()).contains("杭州", "明天", "天气");
        assertThat(plan.at("/cases/1/input").asText()).isEqualTo("南京的坐标是多少？");
    }

    @Test
    void singleSceneOnlyConstrainsTheMatchingEnvironment() {
        assertThat(PracticeAiRequirements.profile("模拟预约会议室", false, true)).isEqualTo("environment_room");
        assertThat(PracticeAiRequirements.profile("模拟取消订单", false, true)).isEqualTo("environment_order");
        assertThat(PracticeAiRequirements.profile("按模拟天气查场馆", false, true)).isEqualTo("environment_travel");
        assertThat(PracticeAiRequirements.profile("模拟取消订单", false, false)).isNull();
    }

    @Test
    void cannotReplaceRequiredTeamworkOrDialogueWithSingleTurnText() throws Exception {
        var plan = (ObjectNode) mapper.readTree("{\"workflow\":{\"kind\":\"llm\"}}");
        for (String goal : new String[]{"考察多轮对话", "两个 Agent 串联协作"}) {
            assertThatThrownBy(() -> PracticeAiRequirements.apply(goal, plan, java.util.List.of(), true))
                    .isInstanceOf(com.agent.training.common.exception.BusinessException.class);
        }
        assertThatCode(() -> PracticeAiRequirements.apply("无需多轮对话，做一次分类", plan,
                java.util.List.of(), true)).doesNotThrowAnyException();
    }

    private ObjectNode task(String workflow) throws Exception {
        var task = mapper.createObjectNode().put("schemaVersion", 1).put("mode", "workflow").put("name", "新题");
        new PracticeAiWorkflow().build(task, mapper.readTree(workflow), model);
        var draft = new TaskConfigImportService(mapper, null, null).preview(task).draft();
        for (var key : new String[]{"answerGraph", "templateGraph"}) GradingPlan.compile(draft.path(key), null);
        assertThat(draft.path("templateGraph").toString()).doesNotContain("私有指令");
        return task;
    }

    private GenericGradingDraft grading(String workflow, String test) throws Exception {
        var plan = mapper.createObjectNode().put("inputFormat", "问题").put("outputFormat", "答案");
        plan.set("workflow", mapper.readTree(workflow));
        var cases = plan.putArray("cases");
        for (int i = 0; i < 2; i++) {
            var item = (ObjectNode) mapper.readTree(test);
            cases.add(item.put("name", "用例" + i).put("public", i == 0));
            if (item.has("dialogue")) ((ObjectNode) item.at("/dialogue/0")).put("question", "登记" + i);
            else item.put("input", "提问" + i);
        }
        var dataset = workflow.contains("knowledge") ? UUID.randomUUID() : null;
        return GenericGradingDraft.validate(new PracticeAiGrading().build(plan, "B3001", model.id(), dataset));
    }

    @Test
    void preservesRequestedProcessChecksWithoutRequiringThemOnEveryProblem() throws Exception {
        var plan = (ObjectNode) mapper.readTree("""
                {"workflow":{"kind":"branch"},"cases":[{"mode":"text"}]}
                """);
        PracticeAiRequirements.apply("根据关键词分流", plan, java.util.List.of(), true);
        assertThat(plan.at("/cases/0/action").isMissingNode()).isTrue();
        PracticeAiRequirements.apply("考察条件分支并核验实际分支", plan, java.util.List.of(), true);
        assertThat(plan.at("/cases/0/action").asText()).isEqualTo("if-else");
        var inventory = (ObjectNode) mapper.readTree("""
                {"workflow":{"kind":"tool","tool":"library.stock"},"cases":[
                {"mode":"environment","variants":true,"scenario":{"kind":"stock","evidence":false}}]}
                """);
        PracticeAiRequirements.apply("库存题，核验工具目标", inventory, java.util.List.of(), true);
        assertThat(inventory.at("/cases/0/scenario/evidence").asBoolean()).isTrue();
    }

    @Test
    void dialogueUsesPerCaseHistoryAndDoesNotPreloadAnswersIntoGraph() throws Exception {
        String spec = """
                {"kind":"dialogue","instruction":"私有指令"}
                """;
        assertThat(task(spec).at("/answerGraph/graph/nodes/1/data/history_turns").asInt()).isEqualTo(4);
        var grading = grading(spec, """
                {"input":"去哪取件","dialogue":[{"question":"约定","expected":"已登记"}],"mode":"text","expected":"西门"}
                """);
        assertThat(grading.cases().get(1).dialogue().get(0).question()).isEqualTo("登记1");
        assertThatThrownBy(() -> grading(spec, "{\"mode\":\"text\",\"expected\":\"西门\"}"))
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    void extractAndTeamCompileWithBoundOutputsAndActions() throws Exception {
        String extract = """
                {"kind":"extract","instruction":"私有指令","fields":["姓名","专业"],"separator":"|"}
                """;
        var graph = task(extract);
        assertThat(graph.at("/answerGraph/graph/nodes/1/data/parameters").size()).isEqualTo(2);
        assertThat(graph.at("/answerGraph/graph/nodes/1/data/instruction").asText()).contains("field1", "field2", "JSON");
        assertThat(graph.path("templateGraph").toString()).doesNotContain("下游模板");
        assertThat(grading(extract, "{\"mode\":\"text\",\"expected\":\"甲|中文\"}").cases().get(0).action())
                .isEqualTo("parameter-extractor");
        String team = """
                {"kind":"team","first":"私有指令","second":"只返回代码"}
                """;
        assertThat(task(team).at("/answerGraph/graph/nodes/2/data/query").asText()).contains(".text#");
        assertThat(grading(team, "{\"mode\":\"text\",\"expected\":\"N02\"}").cases().get(1).action())
                .isEqualTo("teamwork");
    }

    @Test
    void liveUsesActualReceiptAndForbidsAuthorSuppliedAnswers() throws Exception {
        String spec = """
                {"kind":"live","source":"geo"}
                """;
        assertThat(task(spec).path("answerGraph").toString()).contains("geo.locate", "geo.weather");
        var test = grading(spec, "{\"mode\":\"live\",\"tool\":\"geo.weather\"}").cases().get(0);
        assertThat(test.checks().get(0).type()).isEqualTo(LIVE_RESULT);
        assertThat(test.action()).isEqualTo("tools:geo.locate,geo.weather");
        assertThatThrownBy(() -> grading(spec, "{\"mode\":\"text\",\"expected\":\"晴\"}"))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> grading(spec, "{\"mode\":\"live\",\"tool\":\"paper.title\"}"))
                .isInstanceOf(RuntimeException.class);
        for (String kind : new String[]{"paper", "sun"}) task(spec.replace("geo", kind));
    }

    @Test
    void checksActualPassageAlongsideAnswerAndCitation() throws Exception {
        var result = grading("{\"kind\":\"knowledge\"}", """
                {"mode":"citation","expected":"周二 [R-01]","citation":"R-01","reference":"每周二开放"}
                """);
        assertThat(result.cases().get(0).checks()).extracting(GenericGradingConfig.Check::type)
                .containsExactly(EQUALS, RETRIEVED, CITATION);
        assertThat(result.cases().get(1).checks().get(2).retrievalNodeId()).isEqualTo("search");
    }
}
