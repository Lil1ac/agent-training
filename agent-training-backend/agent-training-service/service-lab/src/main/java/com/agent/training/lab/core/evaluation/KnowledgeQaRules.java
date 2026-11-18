package com.agent.training.lab.core.evaluation;

import com.agent.training.task.dto.KnowledgeQaGradingConfig;
import com.fasterxml.jackson.databind.JsonNode;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import static com.agent.training.lab.core.evaluation.MeetingNotesEvaluation.*;

/** 只使用引擎返回的真实节点输出核验引用，不将答复中的自报来源当成证据。 */
final class KnowledgeQaRules {
    private static final String CITATION_CODE = "[A-Z][A-Z0-9_]*-[A-Z0-9_-]{1,31}";
    private static final Pattern CITATION = Pattern.compile("\\[(" + CITATION_CODE + ")]");
    private static final Pattern INDEXED_CITATION_PREFIX = Pattern.compile("\\A" + CITATION_CODE + "]");
    private static final Pattern SPACES = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);
    private static final int MAX_EVIDENCE_LENGTH = 2400;
    private static final int MAX_ANSWER_LENGTH = 8000;

    record Result(List<Check> checks, List<Evidence> evidence, Status status) {}

    private KnowledgeQaRules() {}

    static Result assess(KnowledgeQaGradingConfig.Case test, String answer, JsonNode outputs, UUID dataset) {
        if (outputs == null || !outputs.path("result").isArray()) {
            return new Result(List.of(check("RETRIEVAL", Status.REVIEW_REQUIRED, "没有可核验的检索结果")), List.of(), Status.REVIEW_REQUIRED);
        }
        List<Evidence> evidence = new ArrayList<>();
        Set<String> retrievedCitations = new LinkedHashSet<>();
        boolean matchedReference = false;
        String required = citationCode(test.citation());
        for (JsonNode hit : outputs.path("result")) {
            String source = hit.path("metadata").path("dataset_id").asText();
            String text = hit.path("content").asText();
            if (!dataset.toString().equals(source) || !hit.path("content").isTextual()) {
                return new Result(List.of(check("RETRIEVAL", Status.REVIEW_REQUIRED, "检索来源未能核验")),
                        List.copyOf(evidence), Status.REVIEW_REQUIRED);
            }
            String indexedText = Normalizer.normalize(text, Normalizer.Form.NFKC).stripLeading();
            // Dify 段落索引会移除片段开头的“[”。仅修复已验证来源片段开头的引用，保留原文供教师复核。
            String verifiableText = INDEXED_CITATION_PREFIX.matcher(indexedText).lookingAt() ? "[" + indexedText : indexedText;
            Set<String> codes = citations(verifiableText);
            retrievedCitations.addAll(codes);
            boolean matches = required != null && codes.contains(required)
                    && normalized(verifiableText).contains(normalized(test.referenceText()));
            matchedReference |= matches;
            String label = matches ? required : codes.stream().findFirst().orElse(null);
            evidence.add(new Evidence(label, evidenceText(text, matches ? test.referenceText() : null)));
        }
        var checks = new ArrayList<Check>();
        checks.add(check("RETRIEVAL", Status.PASSED, "已执行指定资料的检索"));
        boolean answerOk = answer != null && !answer.isBlank() && answer.length() <= MAX_ANSWER_LENGTH;
        checks.add(check("ANSWER", answerOk ? Status.PASSED : Status.FAILED,
                answerOk ? "已生成可评审答案" : "未输出有效答案"));
        if (required == null) {
            boolean noCitation = answer != null && citations(answer).isEmpty();
            checks.add(check("CITATION", noCitation ? Status.PASSED : Status.FAILED,
                    noCitation ? "无依据场景未给出条款引用" : "无依据场景不应给出条款引用"));
        } else {
            checks.add(check("SOURCE_HIT", matchedReference ? Status.PASSED : Status.FAILED,
                    matchedReference ? "检索结果包含本用例所需条款" : "检索结果未命中本用例所需条款"));
            Set<String> provided = answer == null ? Set.of() : citations(answer);
            boolean citationOk = provided.contains(required) && retrievedCitations.containsAll(provided);
            checks.add(check("CITATION", citationOk ? Status.PASSED : Status.FAILED,
                    citationOk ? "条款编号可在实际检索结果中核对" : "缺少所需条款引用，或引用了本次未检索到的条款"));
        }
        Status status = checks.stream().anyMatch(check -> check.status() == Status.FAILED) ? Status.FAILED : Status.PASSED;
        return new Result(List.copyOf(checks), List.copyOf(evidence), status);
    }

    static String evidenceText(String value, String reference) {
        if (value.length() <= MAX_EVIDENCE_LENGTH) return value;
        int match = reference == null ? 0 : Math.max(0, value.indexOf(reference));
        int from = Math.max(0, Math.min(match - 100, value.length() - MAX_EVIDENCE_LENGTH));
        return value.substring(from, from + MAX_EVIDENCE_LENGTH);
    }

    static String citationCode(String value) {
        if (value == null || value.isBlank()) return null;
        String normalized = Normalizer.normalize(value.strip(), Normalizer.Form.NFKC);
        return normalized.startsWith("[") && normalized.endsWith("]") ? normalized.substring(1, normalized.length() - 1)
                : normalized;
    }

    static Set<String> citations(String text) {
        var result = new LinkedHashSet<String>();
        var match = CITATION.matcher(Normalizer.normalize(text, Normalizer.Form.NFKC));
        while (match.find()) {
            result.add(match.group(1));
        }
        return result;
    }

    static String normalized(String text) {
        return SPACES.matcher(Normalizer.normalize(text, Normalizer.Form.NFKC)).replaceAll("");
    }

    private static Check check(String code, Status status, String message) {
        return new Check(code, status, message);
    }
}
