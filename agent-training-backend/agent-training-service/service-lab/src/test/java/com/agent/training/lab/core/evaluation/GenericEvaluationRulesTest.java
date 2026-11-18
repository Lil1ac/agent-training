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
                .status()).isEqualTo(REVIEW_REQUIRED);
        assertThat(GenericEvaluationRules.deterministic(citation, outputs, Map.of("retriever", evidence), UUID.randomUUID(), mapper)
                .status()).isEqualTo(REVIEW_REQUIRED);
        outputs.put("result", "要由辅导员审批 [A-01] 同时按 [A-07] 处理");
        assertThat(GenericEvaluationRules.deterministic(citation, outputs, Map.of("retriever", evidence), dataset, mapper)
                .status()).isEqualTo(FAILED);
    }

    @Test
    void validatesDynamicSemanticIdsAndActualEvidence() throws Exception {
        Check first = semantic("fidelity");
        Check second = semantic("reinvention");
        var judge = new GenericEvaluationJudge(null, null, null, mapper);
        var items = List.of(new GenericEvaluationJudge.Item(first.id(), first.criterion(), null, "湿地保护", List.of()),
                new GenericEvaluationJudge.Item(second.id(), second.criterion(), null, "文章提到巡护", List.of()));

        var result = judge.parse("""
                {"judgments":[{"code":"reinvention","status":"PASSED","message":"有摘录","evidence":"巡护"},
                {"code":"fidelity","status":"PASSED","message":"缺证据","evidence":"编造片段"}]}
                """, items, Map.of(first.id(), first, second.id(), second));
        assertThat(result).extracting(MeetingNotesEvaluation.Judgment::status).containsExactly(REVIEW_REQUIRED, PASSED);
        assertThat(result).extracting(MeetingNotesEvaluation.Judgment::code).containsExactly("fidelity", "reinvention");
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
}
