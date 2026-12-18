package com.agent.training.task.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.*;

class PracticePublicationTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private static final String CONFIG = """
            {"enabled":true,"practice":{"code":"A1005","inputFormat":"书名","outputFormat":"馆藏地点",
              "hints":["先查馆藏"],"solution":"查询馆藏再返回地点","maxTools":1},
              "cases":[
                {"name":"公开查询","inputs":{"question":"山海经"},"sample":"二楼","weight":1,
                 "checks":[{"id":"a","label":"楼层","type":"EQUALS","output":"answer","expected":"二楼"}]},
                {"name":"隐藏查询","inputs":{"question":"隐藏书名"},"weight":3,
                 "checks":[{"id":"b","label":"私有规则","type":"EQUALS","output":"answer","expected":"隐藏楼层"}]}
              ]}
            """;

    @Test
    void rejectsImpossibleActionBudgetsBeforeRunningTheGraph() throws Exception {
        for (String rule : new String[]{
                "{\"action\":\"any-tool\",\"exactTools\":0}",
                "{\"action\":\"tool:library.stock\",\"exactTools\":0}",
                "{\"action\":\"no-tool\",\"exactTools\":1}",
                "{\"action\":\"tools:travel.weather,travel.hours\"}",
                "{\"action\":\"agent\"}",
                "{\"action\":\"knowledge-retrieval\"}",
                "{\"exactTools\":2}"}) {
            var problem = (com.fasterxml.jackson.databind.node.ObjectNode) mapper.readTree(CONFIG);
            problem.withObject("/practice").put("maxModels", 0);
            problem.withObject("/cases/0").setAll((com.fasterxml.jackson.databind.node.ObjectNode) mapper.readTree(rule));
            assertThatThrownBy(() -> GenericGradingDraft.validate(problem))
                    .isInstanceOf(com.agent.training.common.exception.BusinessException.class)
                    .hasMessageContaining("公开查询");
        }
        var valid = mapper.readTree(CONFIG.replace("\"weight\":3", "\"weight\":3,\"action\":\"no-tool\",\"exactTools\":0"));
        assertThat(GenericGradingDraft.validate(valid).cases().get(1).exactTools()).isZero();
    }

    @Test
    void anyToolRequiresANonzeroBudgetWithoutImposingAnExactCount() throws Exception {
        var problem = (com.fasterxml.jackson.databind.node.ObjectNode) mapper.readTree(CONFIG);
        problem.withObject("/cases/0").put("action", "any-tool");
        var test = GenericGradingDraft.validate(problem).cases().get(0);
        assertThat(test.action()).isEqualTo("any-tool");
        assertThat(test.exactTools()).isNull();

        problem.withObject("/practice").put("maxTools", 0);
        assertThatThrownBy(() -> GenericGradingDraft.validate(problem))
                .isInstanceOf(com.agent.training.common.exception.BusinessException.class)
                .hasMessageContaining("公开查询").hasMessageContaining("工具");
    }

    @Test
    void mixedCasesRoundTripAndRequireBothVisibilities() throws Exception {
        var draft = GenericGradingDraft.validate(mapper.readTree(CONFIG));
        assertThat(mapper.readValue(mapper.writeValueAsBytes(draft), GenericGradingDraft.class)).isEqualTo(draft);
        var config = new com.agent.training.task.dto.GenericGradingConfig(1, true, null, null,
                draft.cases(), null, null, null, null, draft.practice());
        String publicJson = mapper.writeValueAsString(com.agent.training.task.dto.PracticeProblem.from(config));
        assertThat(publicJson).contains("山海经", "二楼", "\"totalWeight\":4")
                .doesNotContain("隐藏", "私有规则", "checks");
        for (String body : new String[]{CONFIG.replace("\"sample\":\"二楼\",", ""),
                CONFIG.replace("\"weight\":3", "\"weight\":0"), CONFIG.replace("隐藏书名", "山海经"),
                CONFIG.replace("\"maxTools\":1", "\"maxTools\":-1")}) {
            assertThatThrownBy(() -> GenericGradingDraft.validate(mapper.readTree(body)))
                    .isInstanceOf(com.agent.training.common.exception.BusinessException.class);
        }
    }
}
