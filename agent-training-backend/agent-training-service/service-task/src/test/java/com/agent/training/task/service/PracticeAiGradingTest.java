package com.agent.training.task.service;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.task.dto.GenericGradingConfig;
import com.agent.training.task.dto.PracticeProblem;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static com.agent.training.task.dto.GenericGradingConfig.CheckType.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PracticeAiGradingTest {
    private static final UUID MODEL = UUID.randomUUID();
    private final ObjectMapper mapper = new ObjectMapper();
    private final PracticeAiGrading compiler = new PracticeAiGrading();

    private ObjectNode plan() throws Exception {
        return (ObjectNode) mapper.readTree("""
                {"workflow":{"kind":"agent","instruction":"按需要查询工具","tools":["travel.weather","travel.hours"]},
                 "inputFormat":"城市或问候","outputFormat":"输出 answer","hints":["先判断意图"],
                 "cases":[
                   {"name":"直接回答","input":" 你好 ","public":true,"mode":"text","expected":"您好","action":"no-tool"},
                   {"name":"隐藏行程","input":"苏州一日游","public":false,"mode":"words","expected":"晴 拙政园 07:30",
                    "include":["晴","拙政园","07:30"],"exclude":["小雨"],"action":"tools:travel.weather,travel.hours"}
                 ]}
                """);
    }

    @Test
    void emitsDeterministicChecksAndPublishesOnlyPublicCases() throws Exception {
        var plan = plan();
        var config = compiler.build(plan, "B2001", MODEL);
        assertThat(config).isEqualTo(compiler.build(plan, "B2001", MODEL));
        assertThat(config.has("judgeModelId")).isFalse();
        var draft = GenericGradingDraft.validate(config);
        var visible = draft.cases().get(0);
        assertThat(visible.inputs().get("question")).isEqualTo(" 你好 ");
        assertThat(visible.checks().get(0).type()).isEqualTo(EQUALS);
        assertThat(visible.checks().get(0).expected().textValue()).isEqualTo(visible.sample()).isEqualTo("您好");
        var hidden = draft.cases().get(1);
        assertThat(hidden.sample()).isNull();
        assertThat(hidden.action()).isEqualTo("tools:travel.weather,travel.hours");
        assertThat(hidden.checks()).extracting(GenericGradingConfig.Check::type)
                .containsExactly(CONTAINS, CONTAINS, CONTAINS, EXCLUDES);
        assertThat(hidden.checks()).extracting(check -> check.expected().textValue())
                .containsExactly("晴", "拙政园", "07:30", "小雨");
        var checks = draft.cases().stream().flatMap(test -> test.checks().stream()).toList();
        assertThat(checks).extracting(GenericGradingConfig.Check::id).doesNotHaveDuplicates();
        assertThat(checks).allMatch(check -> "answer".equals(check.output()));
        var published = new GenericGradingConfig(1, true, null, null, draft.cases(), null, null, null,
                null, draft.practice());
        assertThat(mapper.writeValueAsString(PracticeProblem.from(published))).contains("您好", "先判断意图")
                .doesNotContain("苏州", "隐藏行程", "拙政园", "小雨", "checks", "instruction", "travel.weather");
    }

    @Test
    void preservesStructuredAnswersAndBindsOnlyTheTrustedJudge() throws Exception {
        var plan = plan();
        plan.remove("hints");
        var first = plan.withObject("/cases/0");
        first.put("mode", "json").putObject("expected").putArray("items").add(2).add(false).add("3");
        var semantic = plan.withObject("/cases/1");
        semantic.remove(List.of("include", "exclude", "action"));
        semantic.put("mode", "semantic").put("criterion", "核对地点与时间，接受同义表述");
        var config = compiler.build(plan, "B2002", MODEL);
        var draft = GenericGradingDraft.validate(config);
        assertThat(draft.practice().hints()).isEmpty();
        assertThat(draft.judgeModelId()).isEqualTo(MODEL);
        var json = draft.cases().get(0);
        assertThat(json.checks().get(0).type()).isEqualTo(JSON_EQUALS);
        assertThat(json.checks().get(0).outputFormat()).isEqualTo(GenericGradingConfig.OutputFormat.JSON);
        assertThat(json.checks().get(0).expected()).isEqualTo(mapper.readTree(json.sample()));
        assertThat(json.sample()).isEqualTo("{\"items\":[2,false,\"3\"]}");
        var rule = draft.cases().get(1).checks().get(0);
        assertThat(rule.type()).isEqualTo(SEMANTIC);
        assertThat(rule.criterion()).isEqualTo("核对地点与时间，接受同义表述");
        assertThat(rule.referenceText()).isEqualTo("晴 拙政园 07:30");
        assertThat(draft.cases().get(1).sample()).isNull();
        assertThatThrownBy(() -> compiler.build(plan, "B2002", null)).isInstanceOf(BusinessException.class);
        semantic.remove("criterion");
        reject(plan);
        semantic.put("criterion", "核对地点").put("expected", "甲".repeat(2001));
        reject(plan);
        first.put("mode", "json").put("expected", "[1,2]");
        semantic.put("expected", "苏州");
        reject(plan);
    }

    @Test
    void rejectsNumbersThatWouldChangeBetweenDraftAndPreview() throws Exception {
        var plan = plan();
        var items = plan.withObject("/cases/0").put("mode", "json").putObject("expected").putArray("items");
        items.add(9007199254740993L);
        reject(plan);
        items.removeAll().add("9007199254740993");
        assertThat(compiler.build(plan, "B2003", MODEL).at("/cases/0/sample").textValue())
                .contains("\"9007199254740993\"");
    }

    @Test
    void rejectsUntypedInputsIllegalFieldsContradictionsAndMissingVisibility() throws Exception {
        for (String patch : List.of(
                "{\"name\":\"直接回答\"}",
                "{\"input\":\" 你好 \"}",
                "{\"public\":\"false\"}",
                "{\"public\":true}",
                "{\"input\":true}",
                "{\"expected\":[]}",
                "{\"include\":[]}",
                "{\"include\":[\"晴\",\"晴\"]}",
                "{\"include\":[\"雨天\"]}",
                "{\"exclude\":[\"07:30\"]}",
                "{\"criterion\":\"绕过\"}",
                "{\"检查项中的隐藏内容\":\"任意数据\"}",
                "{\"checks\":[]}",
                "{\"mode\":\"TRAJECTORY\"}")) {
            var plan = plan();
            plan.withObject("/cases/1").setAll((ObjectNode) mapper.readTree(patch));
            reject(plan);
        }
        for (String key : List.of("public", "input", "name", "mode", "expected", "include")) {
            var plan = plan();
            plan.withObject("/cases/1").remove(key);
            reject(plan);
        }
        var plan = plan();
        plan.withObject("/cases/0").put("expected", " 您好");
        reject(plan);
    }

    @Test
    void enforcesLimitsBeforeGeneratingDraft() throws Exception {
        var tooMany = plan();
        var cases = tooMany.withArray("cases");
        while (cases.size() < 13) {
            int n = cases.size();
            cases.addObject().put("name", "用例" + n).put("input", "提问" + n)
                    .put("mode", "text").put("expected", "你好").put("public", false);
        }
        reject(tooMany);
        var tooLong = plan();
        tooLong.withObject("/cases/0").put("input", "甲".repeat(4001));
        reject(tooLong);
        var tooManyKeywords = plan();
        for (int i = 0; i < 9; i++) tooManyKeywords.withArray("/cases/1/exclude").add("排除" + i);
        reject(tooManyKeywords);
        var hints = plan();
        for (int i = 0; i < 8; i++) hints.withArray("hints").add("提示" + i);
        reject(hints);
    }

    @Test
    void verifiesRequiredActionsAgainstTheReferenceWorkflow() throws Exception {
        var plan = plan();
        plan.withObject("/cases/0").remove("action");
        var test = plan.withObject("/cases/1");
        for (String action : List.of("no-tool", "any-tool", "agent", "tool:travel.weather",
                "tools:travel.weather,travel.hours,travel.weather")) {
            test.put("action", action);
            assertThat(compiler.build(plan, "B2003", MODEL).at("/cases/1/action").textValue()).isEqualTo(action);
        }
        for (String action : List.of("if-else", "tool:library.stock", "tools:travel.weather,library.stock",
                "tools:travel.weather,travel.hours,travel.weather,travel.hours")) {
            test.put("action", action);
            reject(plan);
        }
        plan.putObject("workflow").put("kind", "tool").put("tool", "travel.weather");
        test.put("action", "tool:travel.weather");
        compiler.build(plan, "B2003", MODEL);
        test.put("action", "no-tool");
        reject(plan);
        plan.putObject("workflow").put("kind", "branch");
        test.put("action", "if-else");
        compiler.build(plan, "B2003", MODEL);
        plan.putObject("workflow").put("kind", "llm");
        reject(plan);
        plan.putObject("workflow").put("kind", "template");
        test.put("action", "any-tool");
        reject(plan);
    }

    private void reject(ObjectNode plan) {
        assertThatThrownBy(() -> compiler.build(plan, "B2003", MODEL))
                .isInstanceOf(BusinessException.class)
                .hasMessageNotContaining("检查项中的隐藏内容").hasMessageNotContaining("隐藏行程")
                .hasMessageNotContaining("拙政园").hasMessageNotContaining("苏州一日游");
    }
}
