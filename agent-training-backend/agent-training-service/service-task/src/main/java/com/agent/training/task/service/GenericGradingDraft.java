package com.agent.training.task.service;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.task.dto.PracticeProblem;
import com.agent.training.common.workflow.plan.ToolCatalog;
import com.agent.training.task.dto.GenericGradingConfig.Case;
import com.agent.training.task.dto.GenericGradingConfig.Check;
import com.agent.training.task.dto.GenericGradingConfig.CheckType;
import com.agent.training.task.dto.GenericGradingConfig.Turn;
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
public record GenericGradingDraft(boolean enabled, UUID datasetId, UUID judgeModelId, List<Case> cases,
                                   @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
                                   PracticeProblem.Settings practice) {
    public GenericGradingDraft(boolean enabled, UUID datasetId, UUID judgeModelId, List<Case> cases) {
        this(enabled, datasetId, judgeModelId, cases, null);
    }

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
        return validate(body, false);
    }

    // 单例试评仍校验输入和规则，但允许教师只提交正在编辑的一条用例。
    static GenericGradingDraft validate(JsonNode body, boolean preview) {
        fields(body, Set.of("enabled", "datasetId", "judgeModelId", "cases", "practice"), "通用判题配置");
        var practice = settings(body.path("practice"));
        require(body.path("enabled").isBoolean(), "判题开关须为布尔值");
        boolean enabled = body.path("enabled").booleanValue();
        UUID dataset = optionalUuid(body.path("datasetId"), "判题共享知识库");
        UUID judge = optionalUuid(body.path("judgeModelId"), "判题模型");
        JsonNode rawCases = body.path("cases");
        int limit = practice == null ? MAX_CASES : 12;
        require(rawCases.isArray() && rawCases.size() <= limit && (!enabled || !rawCases.isEmpty()),
                "最多配置 " + limit + " 个用例，启用时至少需要 1 个");
        var cases = new ArrayList<Case>(rawCases.size());
        Set<String> names = new HashSet<>();
        for (JsonNode rawCase : rawCases) {
            Case validated = parseCase(rawCase, "第 " + (cases.size() + 1) + (practice == null ? " 个隐藏用例" : " 个用例"));
            if (validated.checks().stream().anyMatch(c -> c.type()==CheckType.LIVE_RESULT)) {
                require(practice != null && validated.scenario()==null && validated.inputs().size()==1,
                        "按实时结果评测需要独立的题库用例和一个问题输入");
            }
            require(practice != null || validated.scenario() == null && validated.dialogue() == null, "只有题库用例可使用独立工具环境");
            require(names.add(validated.name()), "用例名称不可重复");
            if (enabled && practice != null) validateAction(validated, practice, dataset);
            cases.add(validated);
        }
        if (practice != null && enabled && !preview) {
            long samples = cases.stream().filter(test -> test.sample() != null).count();
            require(samples > 0 && samples < cases.size(), "题库题目至少需要一条公开样例和一条隐藏用例");
            // 相同问题在不同数据快照中有独立意义，单改名字、判定方式或调整数据行顺序不算新场景。
            require(cases.stream().map(c -> List.of(PracticeScenarios.identity(c), c.dialogue()==null ? List.of() : c.dialogue().stream().map(Turn::question).toList())).distinct().count() == cases.size(), "同一环境中的题库用例输入不可重复");
        }
        if (practice == null && !preview) {
            require(cases.stream().allMatch(test -> test.sample() == null && test.weight() == null && test.action() == null && test.exactTools() == null),
                    "公开样例、权重和行为要求仅用于题库");
        }
        var draft = new GenericGradingDraft(enabled, dataset, judge, List.copyOf(cases), practice);
        boolean retrieval = cases.stream().flatMap(item -> item.checks().stream()).anyMatch(check -> check.retrievalNodeId() != null);
        require(!enabled || !draft.usesJudge() || judge != null, "有语义评审项时须选择判题模型");
        require(!enabled || !retrieval || dataset != null, "有检索或引用检查时须选择判题共享知识库");
        return draft;
    }

    boolean usesJudge() {
        return cases.stream().flatMap(item -> item.checks().stream()).anyMatch(check -> check.type() == CheckType.SEMANTIC);
    }

    private static PracticeProblem.Settings settings(JsonNode raw) {
        if (raw.isMissingNode() || raw.isNull()) return null;
        fields(raw, Set.of("code", "inputFormat", "outputFormat", "hints", "solution", "maxSteps",
                "maxTools", "maxModels", "maxMillis", "solutionGraph", "maxTokens"), "OJ 题面");
        var code = requiredText(raw.path("code"), "题号", 24);
        validateCode(code);
        var hints = new ArrayList<String>();
        if (raw.hasNonNull("hints")) {
            require(raw.path("hints").isArray() && raw.path("hints").size() <= 8, "最多提供 8 条提示");
            raw.path("hints").forEach(item -> hints.add(requiredText(item, "提示", 1000)));
        }
        return new PracticeProblem.Settings(code, requiredText(raw.path("inputFormat"), "输入说明", 2000),
                requiredText(raw.path("outputFormat"), "输出说明", 2000), List.copyOf(hints),
                optional(raw.path("solution"), "公开题解", 12000),
                bounded(raw, "maxSteps", "执行步数上限", 1, 512),
                bounded(raw, "maxModels", "模型调用上限", 0, 256),
                bounded(raw, "maxTools", "工具调用上限", 0, 256),
                bounded(raw, "maxMillis", "执行时限（毫秒）", 1, 65000),
                raw.hasNonNull("solutionGraph") ? raw.get("solutionGraph").deepCopy() : null,
                bounded(raw, "maxTokens", "Token 用量上限", 1, 1_000_000));
    }

    static void validateCode(String code) {
        require(code != null && code.matches("[A-Za-z0-9][A-Za-z0-9_-]{0,23}"),
                "题号限 1 至 24 个字符，请用字母或数字开头，可包含短横线或下划线");
    }

    private static Integer bounded(JsonNode raw, String field, String label, int min, int max) {
        if (!raw.hasNonNull(field)) return null;
        JsonNode value = raw.get(field);
        require(value.isIntegralNumber() && value.canConvertToInt() && value.intValue() >= min && value.intValue() <= max,
                label + "须为 " + min + " 至 " + max + " 的整数");
        return value.intValue();
    }

    private static Case parseCase(JsonNode raw, String label) {
        fields(raw, Set.of("name", "inputs", "checks", "sample", "weight", "action", "exactTools", "scenario", "dialogue"), label);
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
        var scenario = raw.hasNonNull("scenario") ? PracticeScenarios.read(raw.get("scenario")) : null;
        JsonNode rawChecks = raw.path("checks");
        require(rawChecks.isArray() && (scenario != null || !rawChecks.isEmpty()) && rawChecks.size() <= MAX_CHECKS,
                label + "需包含 1 至 12 个规则");
        var checks = new ArrayList<Check>(rawChecks.size());
        Set<String> ids = new HashSet<>();
        if (scenario != null) {
            require(inputs.values().stream().anyMatch(scenario::identifiesTarget), "请在用例输入中写明唯一的环境查询目标");
            checks.add(PracticeScenarios.answer(scenario));
        }
        for (JsonNode rawCheck : rawChecks) {
            if (scenario != null && PracticeScenarios.ANSWER_ID.equals(rawCheck.path("id").asText())) continue;
            Check check = parseCheck(rawCheck, label + "的第 " + (checks.size() + 1) + " 条规则");
            require(ids.add(check.id()), label + "的规则 ID 不可重复");
            checks.add(check);
        }
        require(checks.size() <= MAX_CHECKS, "环境和附加规则合计不超过 12 项");
        String sample = !raw.hasNonNull("sample") ? null : scenario == null
                ? requiredText(raw.get("sample"), "公开样例的预期输出", 4000) : scenario.expected();
        String action = optional(raw.path("action"), "行为要求", 80);
        if (action != null) {
            require(Set.of("agent", "knowledge-retrieval", "question-classifier", "parameter-extractor", "if-else",
                            "iteration", "loop", "any-tool", "no-tool", "teamwork").contains(action)
                            || ToolCatalog.list().stream().anyMatch(t -> ("tool:" + t.name()).equals(action))
                    || validToolSequence(action),
                    "未知的行为要求");
        }
        var dialogue = new ArrayList<Turn>();
        if(raw.hasNonNull("dialogue")) {
            var history=raw.path("dialogue");
            require(history.isArray() && history.size()<=4 && inputs.size()==1 && scenario==null,
                    label + "多轮评测需要一个文本输入，最多四个铺垫轮次");
            for(var turn : history) {
                fields(turn,Set.of("question","expected"),label+"对话");
                dialogue.add(new Turn(requiredText(turn.path("question"),"前置问题",2000),
                        optional(turn.path("expected"),"前置回答要求",2000)));
            }
        }
        var result = new Case(name, Map.copyOf(inputs), List.copyOf(checks), sample,
                bounded(raw, "weight", "用例权重", 1, 100), action,
                bounded(raw, "exactTools", "指定调用次数", 0, 256), scenario, dialogue.isEmpty()?null:List.copyOf(dialogue));
        try {
            result.trajectories();
        } catch (IllegalArgumentException invalid) {
            throw new BusinessException("bad_request", label + "：" + invalid.getMessage());
        }
        return result;
    }

    /** 仅拦截规则本身已互相矛盾的组合。是否走到某一分支仍由实际运行结果决定。 */
    private static void validateAction(Case test, PracticeProblem.Settings limits, UUID dataset) {
        String label = "用例“" + test.name() + "”";
        String action = test.action() == null ? "" : test.action();
        Integer exact = test.exactTools();
        int max = limits.maxTools() == null ? Integer.MAX_VALUE : limits.maxTools();
        if (test.scenario() != null) {
            var scene = test.scenario();
            int needed = scene.evidence() ? ("travel".equals(scene.kind()) && scene.selected() != null ? 2 : 1)
                    : scene.stateful() && Set.of("预约成功", "取消成功").contains(scene.expected()) ? 1 : 0;
            require(needed <= max && (exact == null || needed <= exact) && (needed == 0 || !"no-tool".equals(action)),
                    label + "的工具限制无法完成环境目标");
        }
        require(exact == null || exact <= max, label + "的指定工具次数超过题目上限");
        if (test.dialogue()!=null) require(limits.maxModels()==null || limits.maxModels()>test.dialogue().size(),
                label + "对话各轮至少需要一次模型调用");
        if ("teamwork".equals(action)) {
            require(limits.maxModels()==null || limits.maxModels()>=2, label+"至少需要两次智能体决策");
        } else if ("no-tool".equals(action)) {
            require(exact == null || exact == 0, label + "要求不调用工具，请清空工具次数或设为 0");
        } else if ("any-tool".equals(action) || action.startsWith("tool:")) {
            require(max > 0 && (exact == null || exact > 0), label + "要求调用工具，指定次数和工具上限都不能为 0");
        } else if (action.startsWith("tools:")) {
            int count = action.substring(6).split(",").length;
            require(count <= max && (exact == null || exact == count),
                    label + "的工具顺序要求调用 " + count + " 次，请核对指定次数和工具上限");
        } else if (Set.of("agent", "question-classifier", "parameter-extractor").contains(action)) {
            require(limits.maxModels() == null || limits.maxModels() > 0, label + "的行为需要调用模型，模型上限不能为 0");
        } else if ("knowledge-retrieval".equals(action)) {
            require(dataset != null, label + "要求知识检索，请选择判题共享知识库");
        }
    }

    private static boolean validToolSequence(String action) {
        if (!action.startsWith("tools:")) return false;
        String[] names = action.substring(6).split(",", -1);
        return names.length >= 2 && names.length <= 5 && java.util.Arrays.stream(names)
                .allMatch(name -> ToolCatalog.list().stream().anyMatch(t -> t.name().equals(name)));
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
        require(type == CheckType.EQUALS || type == CheckType.CONTAINS || type == CheckType.TRAJECTORY
                || type == CheckType.EXCLUDES || type == CheckType.LIVE_RESULT || type == CheckType.JSON_EQUALS || expected == null || expected.isNull(),
                label + "无需设置期望值");

        switch (type) {
            case TRAJECTORY -> require(format == OutputFormat.TEXT && path == null, label + "只支持 Agent 的原文输出");
            case FIELD_TYPE -> require(valueType != null, label + "须选择字段类型");
            case EQUALS -> require(isPrimitive(expected), label + "须设置一个 JSON 基本类型期望值");
            case JSON_EQUALS -> require(format == OutputFormat.JSON && expected != null
                    && expected.isContainerNode() && expected.toString().length() <= 4000, label + "须设置 JSON 对象或数组");
            case CONTAINS, EXCLUDES -> require(isPrimitive(expected) && (format == OutputFormat.JSON
                            || expected.isTextual() && !expected.textValue().isBlank()),
                    label + "须设置可匹配的文本或 JSON 基本类型成员");
            case IN_SET -> require(values != null, label + "须设置非空候选值");
            case RETRIEVED -> { }
            case CITATION -> require(retrievalNode != null && (citation == null || reference != null),
                    label + "须选择检索节点，指定引文时还须填写可核验的参考资料");
            case LIVE_RESULT -> require(format == OutputFormat.TEXT && expected!=null && expected.isTextual()
                            && Set.of("paper.title","sun.rise","sun.set","geo.locate","geo.weather",
                                      "travel.weather","travel.plan","library.stock","library.policy","campus.rules","travel.hours")
                               .contains(expected.asText()), label + "请选择实时工具及其作答格式");
            case SEMANTIC -> require(criterion != null, label + "须填写语义评审标准");
        }
        JsonNode expectedValue = type == CheckType.EQUALS || type == CheckType.CONTAINS || type == CheckType.TRAJECTORY
                || type == CheckType.EXCLUDES || type == CheckType.LIVE_RESULT || type == CheckType.JSON_EQUALS ? expected : null;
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
