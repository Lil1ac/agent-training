package com.agent.training.task.service;

import com.agent.training.task.dto.GenericGradingConfig.CheckType;
import com.agent.training.task.dto.GenericGradingConfig.OutputFormat;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GenericGradingDraftTest {
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void keepsTypedJsonRuleOperandsAndNormalizesOptionalPath() throws Exception {
        var draft = GenericGradingDraft.validate(mapper.readTree("""
                {"enabled":true,"cases":[{"name":"新闻分析","inputs":{"article":"一段新闻。"},"checks":[
                  {"id":"keywords","label":"关键词","type":"FIELD_TYPE","output":"analysis","outputFormat":"JSON",
                   "path":"keywords","valueType":"STRING_ARRAY"},
                  {"id":"confidence","label":"置信度","type":"IN_SET","output":"analysis","outputFormat":"JSON",
                   "path":"details.score","values":[2,true,"2",null]},
                  {"id":"missing","label":"空值","type":"EQUALS","output":"analysis","outputFormat":"JSON","path":"details.note","expected":null}
                ]}]}
                """));
        var checks = draft.cases().get(0).checks();
        assertThat(checks.get(0).type()).isEqualTo(CheckType.FIELD_TYPE);
        assertThat(checks.get(0).outputFormat()).isEqualTo(OutputFormat.JSON);
        assertThat(checks.get(1).values().get(0).isNumber()).isTrue();
        assertThat(checks.get(1).values().get(1).isBoolean()).isTrue();
        assertThat(checks.get(1).values().get(2).isTextual()).isTrue();
        assertThat(checks.get(1).values().get(3).isNull()).isTrue();
        assertThat(checks.get(2).expected().isNull()).isTrue();
        assertThat(mapper.readValue(mapper.writeValueAsString(draft), GenericGradingDraft.class)).isEqualTo(draft);
    }

    @Test
    void rejectsPathOnPlainTextAndUnknownRuleTypes() {
        assertThatThrownBy(() -> rule("""
                {"id":"bad","label":"路径","type":"EQUALS","output":"analysis","path":"summary","expected":"摘要"}
                """)).hasMessageContaining("仅用于 JSON");
        assertThatThrownBy(() -> rule("""
                {"id":"bad","label":"路径","type":"EQUALS","output":"analysis","outputFormat":"JSON","path":"summary[*]","expected":"摘要"}
                """)).hasMessageContaining("英文点连接");
        assertThatThrownBy(() -> rule("""
                {"id":"bad","label":"任意表达式","type":"SCRIPT","output":"analysis"}
                """)).hasMessageContaining("不受支持");
    }

    @Test
    void doesNotSilentlyTreatMissingExpectedAsNullOrObjectsAsPrimitiveOperands() {
        assertThatThrownBy(() -> rule("""
                {"id":"bad","label":"缺少期望","type":"EQUALS","output":"analysis"}
                """)).hasMessageContaining("JSON 基本类型期望值");
        assertThatThrownBy(() -> rule("""
                {"id":"bad","label":"比较对象","type":"IN_SET","output":"analysis","values":[{"value":"x"}]}
                """)).hasMessageContaining("候选值须为 JSON 基本类型");
    }

    @Test
    void requiresAResourceBindingOnlyWhenTheActiveRulesNeedIt() throws Exception {
        assertThatThrownBy(() -> rule("""
                {"id":"meaning","label":"意思","type":"SEMANTIC","output":"analysis","criterion":"摘要保留关键事实"}
                """)).hasMessageContaining("判题模型");
        assertThatThrownBy(() -> rule("""
                {"id":"source","label":"资料","type":"RETRIEVED","retrievalNodeId":"retrieve"}
                """)).hasMessageContaining("判题共享知识库");
        assertThat(rule("""
                {"id":"text","label":"输出","type":"CONTAINS","output":"analysis","expected":"会议"}
                """).judgeModelId()).isNull();
    }

    @Test
    void freezesAlternativeToolPathsAndRejectsAmbiguousMocks() throws Exception {
        var check = """
                {"id":"trace","label":"用工具取得证据","type":"TRAJECTORY","output":"answer",
                 "expected":{"agentId":"agent","maxCalls":2,"maxTokens":5000,"paths":[
                   [{"tool":"text.length","arguments":{"text":"书目"},"cite":"value"}],
                   [{"tool":"mcp.catalog","arguments":{"query":"书目"},"response":"命中两条","cite":"text"}]
                 ]}}
                """;
        var draft = rule(check);
        assertThat(draft.cases().get(0).checks().get(0).expected().path("paths")).hasSize(2);
        assertThatThrownBy(() -> rule(check.replace("maxCalls", "unknown"))).hasMessageContaining("字段");
        assertThatThrownBy(() -> rule(check.replace("response", "missing"))).hasMessageContaining("字段");
        assertThatThrownBy(() -> rule(check.replace("5000", "0"))).hasMessageContaining("maxTokens");
        assertThatThrownBy(() -> rule(check.replace("text.length", "mcp.lookup"))).hasMessageContaining("模拟");
        assertThatThrownBy(() -> rule(check.replace("text.length", "math.calculate"))).hasMessageContaining("工具");
    }

    private GenericGradingDraft rule(String check) throws Exception {
        return GenericGradingDraft.validate(mapper.readTree("""
                {"enabled":true,"cases":[{"name":"隐藏","inputs":{},"checks":[%s]}]}
                """.formatted(check)));
    }
}
