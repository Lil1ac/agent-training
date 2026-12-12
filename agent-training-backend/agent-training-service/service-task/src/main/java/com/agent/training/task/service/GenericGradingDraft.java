package com.agent.training.task.service;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.task.dto.GenericGradingConfig.Case;
import com.agent.training.task.dto.GenericGradingConfig.Check;
import com.agent.training.task.dto.GenericGradingConfig.CheckType;
import com.agent.training.task.dto.GenericGradingConfig.OutputFormat;
import com.agent.training.task.dto.GenericGradingConfig.ValueType;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import static com.agent.training.task.service.TaskConfigImportService.fields;
import static com.agent.training.task.service.TaskConfigImportService.optionalText;
import static com.agent.training.task.service.TaskConfigImportService.require;
import static com.agent.training.task.service.TaskConfigImportService.requiredText;

/** 教师可编辑的部分。模型标识、资料版本和协议版本在发布时由平台生成。 */
public record GenericGradingDraft(boolean enabled, UUID datasetId, UUID judgeModelId, List<Case> cases) {
    static final int MAX_INPUT_LENGTH = 12000;
    private static final int MAX_CASES = 6;
    private static final int MAX_CHECKS = 12;
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9_-]{1,64}");
    private static final Pattern PATH = Pattern.compile("[A-Za-z0-9_-]+(?:\\.[A-Za-z0-9_-]+)*");
    private static final Pattern CITATION = Pattern.compile("[A-Z][A-Z0-9_]*-[A-Z0-9_-]+");
    private static final Set<String> CHECK_FIELDS = Set.of("id", "label", "type", "output", "path", "outputFormat",
            "valueType", "expected", "values", "criterion", "retrievalNodeId", "citation", "referenceText");

    static GenericGradingDraft disabled() {
        return new GenericGradingDraft(false, null, null, List.of());
    }

    static GenericGradingDraft validate(JsonNode body) {
        fields(body, Set.of("enabled", "datasetId", "judgeModelId", "cases"), "通用判题配置");
        require(body.path("enabled").isBoolean(), "判题开关须为布尔值");
        boolean enabled = body.path("enabled").booleanValue();
        UUID dataset = optionalUuid(body.path("datasetId"), "判题共享知识库");
        UUID judge = optionalUuid(body.path("judgeModelId"), "判题模型");
        JsonNode rawCases = body.path("cases");
        require(rawCases.isArray() && rawCases.size() <= MAX_CASES && (!enabled || !rawCases.isEmpty()),
                "最多配置 6 个隐藏用例，启用时至少需要 1 个");
        var cases = new ArrayList<Case>(rawCases.size());
        Set<String> names = new HashSet<>();
        for (JsonNode rawCase : rawCases) {
            Case validated = parseCase(rawCase, "第 " + (cases.size() + 1) + " 个隐藏用例");
            require(names.add(validated.name()), "隐藏用例名称不可重复");
            cases.add(validated);
        }
        var draft = new GenericGradingDraft(enabled, dataset, judge, List.copyOf(cases));
        boolean retrieval = cases.stream().flatMap(item -> item.checks().stream()).anyMatch(check -> check.retrievalNodeId() != null);
        require(!enabled || !draft.usesJudge() || judge != null, "有语义评审项时须选择判题模型");
        require(!enabled || !retrieval || dataset != null, "有检索或引用检查时须选择判题共享知识库");
        return draft;
    }

    boolean usesJudge() {
        return cases.stream().flatMap(item -> item.checks().stream()).anyMatch(check -> check.type() == CheckType.SEMANTIC);
    }

    private static Case parseCase(JsonNode raw, String label) {
        fields(raw, Set.of("name", "inputs", "checks"), label);
        String name = requiredText(raw.path("name"), label + "名称", 80);
        JsonNode rawInputs = raw.path("inputs");
        require(rawInputs.isObject() && rawInputs.size() <= 16, label + "输入须为对象，最多 16 项");
        var inputs = new LinkedHashMap<String, String>();
        rawInputs.fields().forEachRemaining(input -> {
            require(!input.getKey().isBlank() && input.getKey().length() <= 128,
                    label + "包含无效的输入变量名");
            require(input.getValue().isTextual() && input.getValue().textValue().length() <= MAX_INPUT_LENGTH,
                    label + "的输入须为不超过 " + MAX_INPUT_LENGTH + " 字符的文本");
            inputs.put(input.getKey(), input.getValue().textValue());
        });
        JsonNode rawChecks = raw.path("checks");
        require(rawChecks.isArray() && !rawChecks.isEmpty() && rawChecks.size() <= MAX_CHECKS,
                label + "需包含 1 至 12 个规则");
        var checks = new ArrayList<Check>(rawChecks.size());
        Set<String> ids = new HashSet<>();
        for (JsonNode rawCheck : rawChecks) {
            Check check = parseCheck(rawCheck, label + "的第 " + (checks.size() + 1) + " 条规则");
            require(ids.add(check.id()), label + "的规则 ID 不可重复");
            checks.add(check);
        }
        return new Case(name, Map.copyOf(inputs), List.copyOf(checks));
    }

    private static Check parseCheck(JsonNode raw, String label) {
        fields(raw, CHECK_FIELDS, label);
        String id = requiredText(raw.path("id"), label + " ID", 64);
        require(ID.matcher(id).matches(), label + " ID 仅可包含字母、数字、短横线和下划线");
        String name = requiredText(raw.path("label"), label + "名称", 80);
        CheckType type = enumValue(CheckType.class, raw.path("type"), label + "类型");
        require(type != null, label + "须选择规则类型");
        String output = optional(raw.path("output"), label + "输出字段", 128);
        String path = optional(raw.path("path"), label + "输出路径", 220);
        OutputFormat format = enumValue(OutputFormat.class, raw.path("outputFormat"), label + "输出格式");
        ValueType valueType = enumValue(ValueType.class, raw.path("valueType"), label + "字段类型");
        String criterion = optional(raw.path("criterion"), label + "评审标准", 1000);
        String retrievalNode = optional(raw.path("retrievalNodeId"), label + "检索节点 ID", 128);
        String citation = readCitation(raw.path("citation"), label);
        String reference = optional(raw.path("referenceText"), label + "参考资料", 2000);
        JsonNode expected = raw.get("expected");
        List<JsonNode> values = readValues(raw.path("values"), label);

        if (type == CheckType.RETRIEVED) {
            require(output == null && path == null && format == null && retrievalNode != null,
                    label + "只需选择检索节点，可选填匹配资料");
        } else {
            require(output != null, label + "须选择结束节点的输出字段");
            if (format == null) format = OutputFormat.TEXT;
            require(path == null || format == OutputFormat.JSON && PATH.matcher(path).matches(),
                    label + "的字段路径仅用于 JSON 格式，由非空字段或数组下标用英文点连接");
        }
        require(type == CheckType.FIELD_TYPE || valueType == null, label + "无需设置字段类型");
        require(type == CheckType.IN_SET || values == null, label + "无需设置候选值");
        require(type == CheckType.SEMANTIC || criterion == null, label + "无需设置语义评审标准");
        require(type == CheckType.CITATION || citation == null, label + "无需设置引文编号");
        require(type == CheckType.RETRIEVED || type == CheckType.SEMANTIC || type == CheckType.CITATION
                || (reference == null && retrievalNode == null), label + "无需选择检索节点或参考资料");
        require(type == CheckType.EQUALS || type == CheckType.CONTAINS || expected == null || expected.isNull(),
                label + "无需设置期望值");

        switch (type) {
            case FIELD_TYPE -> require(valueType != null, label + "须选择字段类型");
            case EQUALS -> require(isPrimitive(expected), label + "须设置一个 JSON 基本类型期望值");
            case CONTAINS -> require(isPrimitive(expected) && (format == OutputFormat.JSON
                            || expected.isTextual() && !expected.textValue().isBlank()),
                    label + "须设置可匹配的文本或 JSON 基本类型成员");
            case IN_SET -> require(values != null, label + "须设置非空候选值");
            case RETRIEVED -> { }
            case CITATION -> require(retrievalNode != null && (citation == null || reference != null),
                    label + "须选择检索节点，指定引文时还须填写可核验的参考资料");
            case SEMANTIC -> require(criterion != null, label + "须填写语义评审标准");
        }
        JsonNode expectedValue = type == CheckType.EQUALS || type == CheckType.CONTAINS ? expected : null;
        return new Check(id, name, type, output, path, format, valueType, expectedValue, values, criterion, retrievalNode,
                citation, reference);
    }

    private static boolean isPrimitive(JsonNode value) {
        return value != null && (value.isNull() || value.isNumber() || value.isBoolean()
                || (value.isTextual() && value.textValue().length() <= 4000));
    }

    private static List<JsonNode> readValues(JsonNode raw, String label) {
        if (raw.isMissingNode() || raw.isNull()) return null;
        require(raw.isArray() && !raw.isEmpty() && raw.size() <= 16, label + "须填写 1 至 16 个候选值");
        var values = new ArrayList<JsonNode>(raw.size());
        for (JsonNode value : raw) {
            require(isPrimitive(value), label + "的候选值须为 JSON 基本类型");
            values.add(value);
        }
        return List.copyOf(values);
    }

    private static String readCitation(JsonNode node, String label) {
        String value = optional(node, label + "引文编号", 34);
        if (value == null) return null;
        if (value.startsWith("[") && value.endsWith("]")) value = value.substring(1, value.length() - 1);
        require(value.length() <= 32 && CITATION.matcher(value).matches(), label + "引文编号应形如 L-01");
        return value;
    }

    private static UUID optionalUuid(JsonNode raw, String label) {
        String value = optional(raw, label, 36);
        if (value == null) return null;
        try {
            UUID id = UUID.fromString(value);
            require(id.toString().equalsIgnoreCase(value), label + "编号无效");
            return id;
        } catch (IllegalArgumentException invalid) {
            throw new BusinessException("bad_task_config", "请选择有效的" + label);
        }
    }

    private static String optional(JsonNode raw, String label, int limit) {
        if (raw.isNull()) return null;
        String value = optionalText(raw, label, limit, "");
        return value.isBlank() ? null : value;
    }

    private static <E extends Enum<E>> E enumValue(Class<E> type, JsonNode raw, String label) {
        String value = optional(raw, label, 32);
        if (value == null) return null;
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException invalid) {
            throw new BusinessException("bad_task_config", label + "不受支持");
        }
    }
}
