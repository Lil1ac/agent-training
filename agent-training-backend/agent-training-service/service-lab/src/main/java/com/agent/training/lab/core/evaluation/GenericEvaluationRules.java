package com.agent.training.lab.core.evaluation;

import com.agent.training.task.dto.GenericGradingConfig;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.MissingNode;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import static com.agent.training.lab.core.evaluation.MeetingNotesEvaluation.*;
import static com.agent.training.task.dto.GenericGradingConfig.*;

final class GenericEvaluationRules {
    private static final int MAX_VALUE = 48_000;
    private static final Pattern MARKDOWN_JSON = Pattern.compile("(?is)^\\s*```(?:json)?\\s*(.*?)\\s*```\\s*$");
    private static final Pattern CITATION_AT_START = Pattern.compile("^[A-Z][A-Z0-9_]*-[A-Z0-9_-]{1,31}]");

    record Target(JsonNode value, String error) {
        boolean available() { return error == null; }
    }

    private record Hit(String text, Evidence evidence, Set<String> citations) {}

    private GenericEvaluationRules() {}

    static Target target(GenericGradingConfig.Check rule, JsonNode outputs, ObjectMapper mapper) {
        JsonNode value = outputs.path(rule.output());
        if (value.isMissingNode()) return new Target(value, "缺少配置的输出字段");
        if (value.toString().length() > MAX_VALUE) return new Target(value, "输出超过可判题长度");
        if (rule.outputFormat() == OutputFormat.JSON && value.isTextual()) {
            try {
                var fenced = MARKDOWN_JSON.matcher(value.textValue());
                value = mapper.reader().with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                        .with(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
                        .readTree(fenced.matches() ? fenced.group(1) : value.textValue());
                if (value == null || value.isMissingNode()) return new Target(MissingNode.getInstance(), "输出不是有效的 JSON");
            } catch (java.io.IOException invalid) {
                return new Target(MissingNode.getInstance(), "输出不是有效的 JSON");
            }
        }
        if (rule.path() != null && !rule.path().isBlank()) {
            for (String part : rule.path().split("\\.")) {
                if (value.isArray() && part.matches("0|[1-9][0-9]{0,8}")) value = value.path(Integer.parseInt(part));
                else value = value.path(part);
            }
            if (value.isMissingNode()) return new Target(value, "缺少配置的输出字段");
        }
        return new Target(value, null);
    }

    static MeetingNotesEvaluation.Check deterministic(GenericGradingConfig.Check rule, JsonNode outputs,
                                                       Map<String, JsonNode> sources, UUID dataset, ObjectMapper mapper) {
        if (rule.type() == CheckType.RETRIEVED || rule.type() == CheckType.CITATION) {
            return retrieval(rule, outputs, sources, dataset, mapper);
        }
        var target = target(rule, outputs, mapper);
        if (!target.available()) return check(rule, Status.FAILED, target.error());
        JsonNode value = target.value();
        boolean passes = switch (rule.type()) {
            case FIELD_TYPE -> typeMatches(value, rule.valueType());
            case EQUALS -> equivalent(value, expected(rule.expected(), mapper));
            case IN_SET -> rule.values().stream().anyMatch(candidate -> equivalent(value, candidate));
            case JSON_EQUALS -> value.equals(rule.expected());
            case EXCLUDES -> !contains(value, expected(rule.expected(), mapper));
            case CONTAINS -> contains(value, expected(rule.expected(), mapper));
            default -> throw new IllegalArgumentException("Unsupported rule type");
        };
        return check(rule, passes ? Status.PASSED : Status.FAILED,
                passes ? "符合配置要求" : switch (rule.type()) {
                    case FIELD_TYPE -> "输出字段类型不符合要求";
                    case EQUALS, JSON_EQUALS -> "输出字段值不符合要求";
                    case EXCLUDES -> "输出包含需要排除的内容";
                    case IN_SET -> "输出字段值不在允许范围内";
                    default -> "输出缺少指定内容";
                });
    }

    static MeetingNotesEvaluation.Check practice(GenericGradingConfig.Check rule, List<GenericGradingConfig.Check> rules,
                                                  JsonNode outputs, Map<String, JsonNode> sources, UUID dataset,
                                                  ObjectMapper mapper) {
        var result = deterministic(rule, outputs, sources, dataset, mapper);
        if (result.status() == Status.PASSED && rule.type() == CheckType.CONTAINS) {
            var actual = target(rule, outputs, mapper).value();
            if (actual.isTextual() && PracticeFacts.conflicts(actual.asText(), rule, rules)) {
                return check(rule, Status.FAILED, "同一字段包含互相冲突的书名、数量、楼层或时间，请只保留本次查询的结果");
            }
        }
        return result;
    }

    private static MeetingNotesEvaluation.Check retrieval(GenericGradingConfig.Check rule, JsonNode outputs,
                                                          Map<String, JsonNode> sources, UUID dataset, ObjectMapper mapper) {
        var hits = sourceHits(sources.get(rule.retrievalNodeId()), dataset);
        if (hits == null) return check(rule, Status.ERROR, "检索证据暂不可核验");
        if (rule.type() == CheckType.RETRIEVED) {
            boolean found = rule.referenceText() == null || rule.referenceText().isBlank()
                    ? !hits.isEmpty() : hits.stream().anyMatch(hit -> hasReference(rule.referenceText(), hit));
            return check(rule, found ? Status.PASSED : Status.FAILED, found ? "已检索到所需材料" : "未检索到所需材料");
        }
        var target = target(rule, outputs, mapper);
        if (!target.available() || !target.value().isTextual()) return check(rule, Status.FAILED, "缺少可核验的文本引用");
        Set<String> given = KnowledgeQaRules.citations(target.value().textValue());
        String requested = KnowledgeQaRules.citationCode(rule.citation());
        if (requested == null) {
            return check(rule, given.isEmpty() ? Status.PASSED : Status.FAILED,
                    given.isEmpty() ? "未给出条款引用" : "输出不应给出条款引用");
        }
        var retrieved = new LinkedHashSet<String>();
        hits.forEach(hit -> retrieved.addAll(hit.citations()));
        boolean found = given.contains(requested) && retrieved.containsAll(given)
                && hits.stream().anyMatch(hit -> hit.citations().contains(requested) && hasReference(rule.referenceText(), hit));
        return check(rule, found ? Status.PASSED : Status.FAILED,
                found ? "引用可在实际检索结果中核对" : "缺少所需引用，或引用未能在检索结果中核对");
    }

    static List<Evidence> evidence(Map<String, JsonNode> sources, UUID dataset, String retrieval, String reference) {
        if (retrieval == null || retrieval.isBlank()) return List.of();
        var hits = sourceHits(sources.get(retrieval), dataset);
        if (hits == null) return null;
        return hits.stream().limit(10).map(hit -> new Evidence(hit.evidence().citation(),
                KnowledgeQaRules.evidenceText(hit.text(), reference))).toList();
    }

    private static List<Hit> sourceHits(JsonNode source, UUID dataset) {
        if (dataset == null || source == null || !source.path("result").isArray()) return null;
        var hits = new ArrayList<Hit>();
        for (JsonNode raw : source.path("result")) {
            if (!dataset.toString().equals(raw.path("metadata").path("dataset_id").asText())
                    || !raw.path("content").isTextual()) return null;
            String original = raw.path("content").textValue();
            String normalized = Normalizer.normalize(original, Normalizer.Form.NFKC).stripLeading();
            // 索引可能裁掉开头引用的左括号，仅对已经核实来源的数据恢复记号。
            if (CITATION_AT_START.matcher(normalized).lookingAt()) normalized = "[" + normalized;
            var citations = KnowledgeQaRules.citations(normalized);
            hits.add(new Hit(normalized, new Evidence(citations.stream().findFirst().orElse(null), original), citations));
        }
        return List.copyOf(hits);
    }

    private static boolean hasReference(String reference, Hit hit) {
        return reference == null || reference.isBlank() || KnowledgeQaRules.normalized(hit.text())
                .contains(KnowledgeQaRules.normalized(reference));
    }

    static String studentText(JsonNode value) {
        return value.isTextual() ? value.textValue() : value.toString();
    }

    private static boolean typeMatches(JsonNode node, ValueType type) {
        return switch (type) {
            case STRING -> node.isTextual();
            case NUMBER -> node.isNumber();
            case BOOLEAN -> node.isBoolean();
            case ARRAY -> node.isArray();
            case OBJECT -> node.isObject();
            case STRING_ARRAY -> node.isArray() && java.util.stream.StreamSupport
                    .stream(node.spliterator(), false).allMatch(JsonNode::isTextual);
        };
    }

    private static JsonNode expected(JsonNode configured, ObjectMapper mapper) {
        return configured == null ? mapper.getNodeFactory().nullNode() : configured;
    }

    private static boolean equivalent(JsonNode actual, JsonNode expected) {
        // JSON 数值按数学等值判定。字符串、布尔与结构保持原始类型。
        return actual.isNumber() && expected.isNumber()
                ? actual.decimalValue().compareTo(expected.decimalValue()) == 0 : actual.equals(expected);
    }

    private static boolean contains(JsonNode value, JsonNode expected) {
        if (value.isTextual() && expected.isTextual()) return PracticeFacts.contains(value.textValue(), expected.textValue());
        if (value.isArray()) for (JsonNode element : value) if (equivalent(element, expected)) return true;
        return false;
    }

    static MeetingNotesEvaluation.Check check(GenericGradingConfig.Check rule, Status status, String message) {
        return new MeetingNotesEvaluation.Check(rule.id(), status, message, rule.label());
    }
}
