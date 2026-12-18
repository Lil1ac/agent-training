package com.agent.training.lab.core.evaluation;

import com.agent.training.task.dto.GenericGradingConfig;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.agent.training.lab.core.evaluation.MeetingNotesEvaluation.Status.*;
import static com.agent.training.task.dto.GenericGradingConfig.*;
import static org.assertj.core.api.Assertions.*;

class GenericEvaluationRulesTest {
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void detectsContradictionsWithinOneOutputWithoutRejectingRequestedPairs() {
        for (String[] pair : new String[][] {{"3本", "13本"}, {"二楼", "一楼"}, {"07:30", "10:30"},
                {"《活着》", "《边城》"}}) {
            var rules = java.util.Arrays.stream(pair).map(word -> new Check(word, "事实", CheckType.CONTAINS,
                    "answer", null, OutputFormat.TEXT, null, mapper.getNodeFactory().textNode(word),
                    null, null, null, null, null)).toList();
            var mix = mapper.createObjectNode().put("answer", pair[0] + "或" + pair[1]);
            var rule = rules.get(0);
            assertThat(GenericEvaluationRules.practice(rule, List.of(rule), mix, Map.of(), null, mapper).status()).isEqualTo(FAILED);
            assertThat(GenericEvaluationRules.practice(rule, rules, mix, Map.of(), null, mapper).status()).isEqualTo(PASSED);
        }
    }

    @Test
    void quantitiesAndTimesCannotMatchPartOfAnotherValue() {
        for (String[] pair : new String[][] {{"3本", "13本"}, {"3本", "1.3本"}, {"二楼", "十二楼"},
                {"07:30", "107:30"}, {"30天", "130天"}, {"3本", "-3本"}}) {
            var rule = new Check("n", "核对数量", CheckType.CONTAINS, "answer", null, OutputFormat.TEXT, null,
                    mapper.getNodeFactory().textNode(pair[0]), null, null, null, null, null);
            var wrong = mapper.createObjectNode().put("answer", pair[1]);
            assertThat(GenericEvaluationRules.deterministic(rule, wrong, Map.of(), null, mapper).status())
                    .as(pair[1]).isEqualTo(FAILED);
            var right = mapper.createObjectNode().put("answer", "可用" + pair[0] + "。");
            assertThat(GenericEvaluationRules.deterministic(rule, right, Map.of(), null, mapper).status())
                    .isEqualTo(PASSED);
        }
    }

    @Test
    void evaluatesTeacherSelectedPathsAndChecksWithoutAWorkflowSpecificOutputName() throws Exception {
        var outputs = mapper.createObjectNode().put("result", """
                ```json
                {"record":{"words":["生态","湿地"],"count":2.0,"status":"完成","note":null}}
                ```
                """);
        assertThat(grade(rule("words", CheckType.FIELD_TYPE, "record.words", ValueType.STRING_ARRAY, null, null), outputs))
                .isEqualTo(PASSED);
        assertThat(grade(rule("lookup", CheckType.CONTAINS, "record.words", null, json("\"湿地\""), null), outputs))
                .isEqualTo(PASSED);
        assertThat(grade(rule("position", CheckType.EQUALS, "record.words.1", null, json("\"生态\""), null), outputs))
                .isEqualTo(FAILED);
        assertThat(grade(rule("number", CheckType.EQUALS, "record.count", null, json("2"), null), outputs))
                .isEqualTo(PASSED);
        assertThat(grade(rule("enum", CheckType.IN_SET, "record.status", null, null, List.of(json("\"完成\""))), outputs))
                .isEqualTo(PASSED);
        assertThat(grade(rule("explicit-null", CheckType.EQUALS, "record.note", null, json("null"), null), outputs))
                .isEqualTo(PASSED);
        assertThat(grade(rule("absent", CheckType.EQUALS, "record.missing", null, json("null"), null), outputs))
                .isEqualTo(FAILED);
    }

    @Test
    void refusesMalformedAndDuplicateJsonInsteadOfCoercingStrings() throws Exception {
        var rule = rule("number", CheckType.FIELD_TYPE, "count", ValueType.NUMBER, null, null);
        assertThat(grade(rule, mapper.createObjectNode().put("result", "{\"count\":2} extra"))).isEqualTo(FAILED);
        assertThat(grade(rule, mapper.createObjectNode().put("result", "{\"count\":2,\"count\":2}"))).isEqualTo(FAILED);
        assertThat(grade(rule, mapper.createObjectNode().put("result", "{\"count\":\"2\"}"))).isEqualTo(FAILED);
    }

    @Test
    void checksActualRetrievalSourcesAndCitation() throws Exception {
        UUID dataset = UUID.randomUUID();
        var citation = new Check("clause", "条款回查", CheckType.CITATION, "result", null, OutputFormat.TEXT,
                null, null, null, null, "retriever", "[A-01]", "三天由辅导员审批");
        var outputs = mapper.createObjectNode().put("result", "要由辅导员审批 [A-01]");
        var evidence = mapper.createObjectNode();
        evidence.putArray("result").addObject().put("content", "A-01] 三天由辅导员审批")
                .putObject("metadata").put("dataset_id", dataset.toString());
        assertThat(GenericEvaluationRules.deterministic(citation, outputs, Map.of("retriever", evidence), dataset, mapper)
                .status()).isEqualTo(PASSED);
        assertThat(GenericEvaluationRules.deterministic(citation, outputs, Map.of(), dataset, mapper)
                .status()).isEqualTo(ERROR);
        assertThat(GenericEvaluationRules.deterministic(citation, outputs, Map.of("retriever", evidence), UUID.randomUUID(), mapper)
                .status()).isEqualTo(ERROR);
        outputs.put("result", "要由辅导员审批 [A-01] 同时按 [A-07] 处理");
        assertThat(GenericEvaluationRules.deterministic(citation, outputs, Map.of("retriever", evidence), dataset, mapper)
                .status()).isEqualTo(FAILED);
    }

    @Test
    void validatesDynamicSemanticIdsAndActualEvidence() throws Exception {
        Check first = semantic("fidelity");
        Check second = semantic("reinvention");
        var judge = new GenericEvaluationJudge(null, null, mapper);
        var items = List.of(new GenericEvaluationJudge.Item(first.id(), first.criterion(), null, "湿地保护", List.of()),
                new GenericEvaluationJudge.Item(second.id(), second.criterion(), null, "文章提到巡护", List.of()));

        var result = judge.parse("""
                {"judgments":[{"code":"reinvention","status":"PASSED","message":"有摘录","evidence":"E002"},
                {"code":"fidelity","status":"PASSED","message":"引用另一项","evidence":"E002"}]}
                """, items, Map.of(first.id(), first, second.id(), second));
        assertThat(result).extracting(MeetingNotesEvaluation.Judgment::status).containsExactly(ERROR, PASSED);
        assertThat(result).extracting(MeetingNotesEvaluation.Judgment::code).containsExactly("fidelity", "reinvention");
        assertThat(result.get(1).evidence()).isEqualTo("文章提到巡护");
        assertThat(result.get(0).evidence()).isNull();
    }

    private MeetingNotesEvaluation.Status grade(Check rule, JsonNode value) {
        return GenericEvaluationRules.deterministic(rule, value, Map.of(), null, mapper).status();
    }

    private JsonNode json(String value) throws Exception {
        return mapper.readTree(value);
    }

    private static Check rule(String id, CheckType type, String path, ValueType valueType, JsonNode expected,
                              List<JsonNode> values) {
        return new Check(id, id, type, "result", path, OutputFormat.JSON, valueType, expected, values,
                null, null, null, null);
    }

    private static Check semantic(String id) {
        return new Check(id, "教师量规", CheckType.SEMANTIC, "result", null, OutputFormat.TEXT,
                null, null, null, "核对事实", null, null, null);
    }

    @Test void unescapedQuotesInJudgeResponseAreFormatErrorsAndNeverBecomeScores() throws Exception {
        var check = semantic("result");
        var judgments = new GenericEvaluationJudge(null, null, mapper).parse("""
                {"judgments":[{"code":"result","status":"PASSED","message":"结果"42"正确","evidence":"42"}]}
                """, List.of(new GenericEvaluationJudge.Item("result", "核对", null, "42", List.of())),
                Map.of("result", check));
        assertThat(judgments.get(0).status()).isEqualTo(ERROR);
        assertThat(judgments.get(0).message()).contains("JSON");
    }

    @Test void citationsResolveOnlyToTheFrozenSourceNeverTheRubricOrInput() throws Exception {
        var check = semantic("answer");
        var judge = new GenericEvaluationJudge(null, null, mapper);
        var item = new GenericEvaluationJudge.Item(check.id(), "依据", "不作为证据", "第一段\n\n第二段",
                List.of(new MeetingNotesEvaluation.Evidence("R", "检索材料原文")));
        var response = """
                {"judgments":[{"code":"answer","status":"PASSED","message":"有依据","evidence":"E003"}]}
                """;
        var verdict = judge.parse(response, List.of(item), Map.of("answer", check)).get(0);
        assertThat(verdict.evidence()).isEqualTo("检索材料原文");
        assertThat(verdict.status()).isEqualTo(PASSED);
        for (String invalid : List.of("不作为证据", "检索材料原文", "E004", "")) {
            assertThat(judge.parse(response.replace("E003", invalid), List.of(item), Map.of("answer", check))
                    .get(0).status()).isEqualTo(ERROR);
        }
    }

    @Test void evidenceProjectionPreservesUnicodeAndOriginalLinesDeterministically() {
        String material = "开".repeat(239) + "🌿" + "原文";
        var row = new GenericEvaluationJudge.Item("a", "", null, material, List.of());
        var book = new JudgeSources(List.of(row));
        assertThat(book.resolve("a", "E001")).hasSize(239);
        assertThat(book.resolve("a", "E002")).isEqualTo("🌿原文");
        assertThat(book.resolve("b", "E001")).isNull();
        assertThat(book.items()).isEqualTo(new JudgeSources(List.of(row)).items());
        assertThat(book.contract().evidenceIds()).containsExactly("E001", "E002");
    }
}
