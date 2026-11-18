package com.agent.training.lab.core.evaluation;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static com.agent.training.lab.core.evaluation.MeetingNotesEvaluation.Status.*;
import static org.assertj.core.api.Assertions.*;

class MeetingNotesRulesTest {
    private static final Map<String, String> INPUTS = Map.of(
            "topic", "设备交接会",
            "decisions", "- 周五完成盘点",
            "actions", "- 小周周四登记备用机\n- 小李周五核对清册");

    @Test
    void keepsFactsAcrossMarkdownFormattingAndChecksEachAction() {
        var complete = MeetingNotesRules.assess("测试", INPUTS, """
                ## 设备交接会
                1. **周五完成盘点**
                > 小周周四登记备用机
                * 小李周五核对清册
                """);
        assertThat(complete.status()).isEqualTo(PASSED);

        var incomplete = MeetingNotesRules.assess("测试", INPUTS, """
                # 设备交接会
                - 周五完成盘点
                - 小周周四登记备用机
                """);
        assertThat(incomplete.status()).isEqualTo(FAILED);
        assertThat(incomplete.checks()).anyMatch(check -> check.code().equals("ACTIONS") && check.status() == FAILED);
    }

    @Test
    void rejectsMissingMinutesAndHardcodedPublicExample() {
        assertThat(MeetingNotesRules.assess("测试", INPUTS, null).status()).isEqualTo(FAILED);
        assertThat(MeetingNotesRules.assess("测试", INPUTS, "产品周会\n周四发布试用版\n小林周三补齐发布说明").status())
                .isEqualTo(FAILED);
    }

    @Test
    void rebuildsOnlyTheExpectedGraphAndRejectsUnsupportedTemplateLogic() {
        assertThat(MeetingNotesGraph.forEvaluation(graph("# {{ topic }}\n{{ decisions }}\n{{ actions }}")))
                .containsOnlyKeys("nodes", "edges");
        assertThatIllegalArgumentException().isThrownBy(() -> MeetingNotesGraph.forEvaluation(graph("{% if topic %}文本{% endif %}")));
    }

    private static Map<String, Object> graph(String template) {
        List<String> vars = List.of("topic", "decisions", "actions");
        return Map.of("nodes", List.of(
                Map.of("id", "start", "data", Map.of("type", "start", "variables",
                        vars.stream().map(name -> Map.of("variable", name, "type", "paragraph")).toList())),
                Map.of("id", "format", "data", Map.of("type", "template-transform", "template", template, "variables",
                        vars.stream().map(name -> Map.of("variable", name, "value_selector", List.of("start", name))).toList())),
                Map.of("id", "end", "data", Map.of("type", "end", "outputs",
                        List.of(Map.of("variable", "minutes", "value_selector", List.of("format", "output")))))),
                "edges", List.of(Map.of("source", "start", "target", "format"), Map.of("source", "format", "target", "end")),
                "environment_variables", List.of(Map.of("name", "IGNORED", "value", "ignored")));
    }
}
