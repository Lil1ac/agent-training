package com.agent.training.lab.core.evaluation;

import com.agent.training.task.dto.KnowledgeQaGradingConfig;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.agent.training.lab.core.evaluation.MeetingNotesEvaluation.*;
import static org.assertj.core.api.Assertions.assertThat;

class KnowledgeQaRulesTest {
    private static final UUID CORPUS = UUID.randomUUID();
    private static final String REFERENCE = "请假不超过3天由辅导员审批，超过3天由学院审批。";
    private static final KnowledgeQaGradingConfig.Case ANSWERABLE = new KnowledgeQaGradingConfig.Case(
            "边界", "请假3天谁审批？", "辅导员", REFERENCE, "L-01");
    private static final KnowledgeQaGradingConfig.Case UNANSWERABLE = new KnowledgeQaGradingConfig.Case(
            "超出处", "可以事后补交吗？", "说明资料不足", "", null);
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void acceptsOnlyCitationProvenByMatchingActualPassage() {
        var realResults = mapper.valueToTree(Map.of("result", List.of(hit(CORPUS, "[L-01] " + REFERENCE))));
        var matched = KnowledgeQaRules.assess(ANSWERABLE, "由辅导员审批。[L-01]", realResults, CORPUS);
        assertThat(matched.status()).isEqualTo(Status.PASSED);
        assertThat(matched.evidence()).containsExactly(new Evidence("L-01", "[L-01] " + REFERENCE));

        var forged = KnowledgeQaRules.assess(ANSWERABLE, "由辅导员审批。[L-01] [L-99]", realResults, CORPUS);
        assertThat(forged.checks()).anyMatch(check -> check.code().equals("CITATION") && check.status() == Status.FAILED);

        var wrongExcerpt = mapper.valueToTree(Map.of("result", List.of(hit(CORPUS, "[L-01] 其他规定"))));
        assertThat(KnowledgeQaRules.assess(ANSWERABLE, "[L-01]", wrongExcerpt, CORPUS).checks())
                .anyMatch(check -> check.code().equals("SOURCE_HIT") && check.status() == Status.FAILED);
    }

    @Test
    void recognizesCitationPrefixStrippedByParagraphIndexAndRetainsOriginalEvidence() {
        String indexed = "L-01] " + REFERENCE;
        var results = mapper.valueToTree(Map.of("result", List.of(hit(CORPUS, indexed))));
        var referenceWithCitation = new KnowledgeQaGradingConfig.Case(
                ANSWERABLE.name(), ANSWERABLE.question(), ANSWERABLE.expectedFacts(), "[L-01] " + REFERENCE, "L-01");

        for (var test : List.of(ANSWERABLE, referenceWithCitation)) {
            var matched = KnowledgeQaRules.assess(test, "由辅导员审批。[L-01]", results, CORPUS);
            assertThat(matched.status()).isEqualTo(Status.PASSED);
            assertThat(matched.evidence()).containsExactly(new Evidence("L-01", indexed));
        }
        assertThat(KnowledgeQaRules.assess(ANSWERABLE, "L-01] 由辅导员审批。", results, CORPUS).checks())
                .anyMatch(check -> check.code().equals("CITATION") && check.status() == Status.FAILED);
    }

    @Test
    void doesNotRestoreMalformedInteriorCitationOrCombineSeparateSearchResults() {
        var interior = mapper.valueToTree(Map.of("result", List.of(hit(CORPUS, "前言 L-01] " + REFERENCE))));
        assertThat(KnowledgeQaRules.assess(ANSWERABLE, "[L-01]", interior, CORPUS).checks())
                .filteredOn(check -> check.status() == Status.FAILED)
                .extracting(Check::code).containsExactly("SOURCE_HIT", "CITATION");

        var separate = mapper.valueToTree(Map.of("result", List.of(hit(CORPUS, "L-01] 其他规定"), hit(CORPUS, REFERENCE))));
        assertThat(KnowledgeQaRules.assess(ANSWERABLE, "[L-01]", separate, CORPUS).checks())
                .filteredOn(check -> check.status() == Status.FAILED)
                .extracting(Check::code).containsExactly("SOURCE_HIT");
    }

    @Test
    void distinguishesAbsentEvidenceFromARecordedEmptySearch() {
        var empty = mapper.valueToTree(Map.of("result", List.of()));
        assertThat(KnowledgeQaRules.assess(UNANSWERABLE, "当前资料不足", empty, CORPUS).status()).isEqualTo(Status.PASSED);
        assertThat(KnowledgeQaRules.assess(UNANSWERABLE, "当前资料不足。[L-01]", empty, CORPUS).status()).isEqualTo(Status.FAILED);
        assertThat(KnowledgeQaRules.assess(ANSWERABLE, "[L-01]", empty, CORPUS).status()).isEqualTo(Status.FAILED);
        assertThat(KnowledgeQaRules.assess(UNANSWERABLE, "当前资料不足", null, CORPUS).status())
                .isEqualTo(Status.REVIEW_REQUIRED);
        var unknownOrigin = mapper.valueToTree(Map.of("result", List.of(hit(UUID.randomUUID(), "[L-01] " + REFERENCE))));
        assertThat(KnowledgeQaRules.assess(ANSWERABLE, "[L-01]", unknownOrigin, CORPUS).status())
                .isEqualTo(Status.REVIEW_REQUIRED);
    }

    @Test
    void unsupportedModelQuoteBecomesProvisionalAndDuplicateCriterionIsRejected() throws Exception {
        var judge = new KnowledgeQaJudge(null, null, mapper);
        String content = """
                {"judgments":[
                  {"code":"CORRECTNESS","status":"PASSED","message":"结论准确","evidence":"辅导员"},
                  {"code":"COMPLETENESS","status":"PASSED","message":"覆盖完整","evidence":"未出现内容"},
                  {"code":"GROUNDEDNESS","status":"FAILED","message":"依据不足"}
                ]}
                """;
        var judgments = judge.parse(content, "应由辅导员审批。", List.of());
        assertThat(judgments).extracting(Judgment::status).containsExactly(Status.PASSED, Status.REVIEW_REQUIRED, Status.FAILED);
        assertThat(judgments).allMatch(item -> item.confirmedStatus() == null);
        assertThat(judge.parse(content.replace("GROUNDEDNESS", "CORRECTNESS"), "应由辅导员审批。", List.of()))
                .allMatch(item -> item.status() == Status.REVIEW_REQUIRED);
    }

    private static Map<String, Object> hit(UUID dataset, String content) {
        return Map.of("metadata", Map.of("dataset_id", dataset.toString()), "content", content);
    }
}
