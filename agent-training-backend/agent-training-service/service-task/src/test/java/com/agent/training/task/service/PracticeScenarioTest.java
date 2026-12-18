package com.agent.training.task.service;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.task.dto.GenericGradingConfig;
import com.agent.training.task.dto.PracticeProblem;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.*;

class PracticeScenarioTest {
    @Test
    void onePublicStockExampleGeneratesIndependentHiddenQuestions() throws Exception {
        var plan = json.readTree("""
                {"workflow":{"kind":"tool","tool":"library.stock"},"inputFormat":"书名","outputFormat":"工具原文",
                 "cases":[{"name":"馆藏","input":"《活着》能借吗","public":true,"mode":"environment","variants":true,
                     "scenario":{"kind":"stock","target":"活着","evidence":true,
                         "rows":[{"key":"活着","value":"3","place":"二楼"},{"key":"围城","value":"2","place":"一楼"}]}}]}
                """);
        var config = new PracticeAiGrading().build(plan, "C2001", null);
        var tests = GenericGradingDraft.validate(config).cases();
        assertThat(tests).hasSize(4);
        assertThat(tests.get(0).sample()).isEqualTo("《活着》可借3本，位于二楼。");
        assertThat(tests.subList(1, 4)).allMatch(item -> item.sample() == null);
        assertThat(tests.stream().map(item -> item.checks().get(0).expected().asText()))
                .contains("《活着》可借7本，位于二楼。", "《活着》可借0本，位于二楼。", "《围城》可借2本，位于一楼。");
    }

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void sameQuestionCanUseDifferentEnvironmentsButTeacherCannotOverrideTheDerivedAnswer() throws Exception {
        ObjectNode config = (ObjectNode) json.readTree("""
                {"enabled":true,"practice":{"code":"D101","inputFormat":"书名","outputFormat":"仅数字","hints":[]},
                 "cases":[{"name":"原库存","inputs":{"question":"还有几本活着"},"checks":[],"sample":"编造的答案",
                 "scenario":{"kind":"stock","target":"活着","format":"count","evidence":true,
                    "rows":[{"key":"活着","value":"3","place":"二楼"}]}}]}
                """);
        var tests = config.withArray("cases");
        ObjectNode hidden = tests.addObject().setAll((ObjectNode) tests.get(0).deepCopy());
        hidden.remove("sample");
        hidden.put("name", "库存变化");
        assertThatThrownBy(() -> GenericGradingDraft.validate(config)).isInstanceOf(BusinessException.class);
        hidden.withObject("/scenario/rows/0").put("value", "7");
        var draft = GenericGradingDraft.validate(config);
        assertThat(draft.cases().get(0).sample()).isEqualTo("3");
        assertThat(draft.cases().get(1).checks().get(0).expected().asText()).isEqualTo("7");
        assertThat(GenericGradingDraft.validate(json.valueToTree(draft))).isEqualTo(draft);
        var paper = PracticeProblem.from(new GenericGradingConfig(1, true, null, null,
                draft.cases(), null, null, null, null, draft.practice()));
        assertThat(json.writeValueAsString(paper)).doesNotContain("库存变化", "二楼", "scenario", "\"7\"");
        hidden.withObject("/scenario").put("external", true);
        assertThatThrownBy(() -> GenericGradingDraft.validate(config)).isInstanceOf(BusinessException.class);
    }
}
