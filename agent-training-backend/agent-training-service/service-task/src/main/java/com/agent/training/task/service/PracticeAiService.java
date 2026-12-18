package com.agent.training.task.service;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.model.dto.PlatformModelBinding;
import com.agent.training.task.dto.GenericGradingConfig;
import com.agent.training.task.dto.PracticeTrial;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static com.agent.training.task.service.TaskConfigImportService.fields;
import static com.agent.training.task.service.TaskConfigImportService.requiredText;

/** 模型只提供题目内容。服务端负责平台绑定、图协议、检查项、题号和草稿状态。 */
@Service
public class PracticeAiService {
    private static final Set<String> FIELDS = Set.of("name", "description", "difficulty", "tags",
            "inputFormat", "outputFormat", "hints", "limits", "workflow", "cases");
    private final TaskAiGenerationService generation;
    private final PracticeAiWorkflow workflow;
    private final PracticeAiGrading grading;
    private final PracticeTemplates drafts;
    private final Resource prompt;

    public PracticeAiService(TaskAiGenerationService generation, PracticeAiWorkflow workflow,
                             PracticeAiGrading grading, PracticeTemplates drafts,
                             @Value("classpath:task-ai/practice.md") Resource prompt) {
        this.generation = generation;
        this.workflow = workflow;
        this.grading = grading;
        this.drafts = drafts;
        this.prompt = prompt;
    }

    public UUID create(UUID teacher, UUID modelId, String requirement) {
        return drafts.savePackage(propose(teacher, modelId, requirement, null, List.of(), 1, 1, List.of(), null).draft(), teacher);
    }

    record Proposal(PracticeTemplates.Package draft, PlatformModelBinding model, JsonNode workflow) {}
    record Repair(String analysis, ObjectNode graph) {}
    record Correction(PlatformModelBinding model, String feedback) {}
    // 只使用平台内置提示，禁止直接转发可能包含私有字段的编译错误。
    static final class InvalidPlan extends BusinessException {
        final PlatformModelBinding model;
        InvalidPlan(PlatformModelBinding model, String safeMessage) {
            super(502, safeMessage);
            this.model = model;
        }
    }

    Proposal propose(UUID teacher, UUID modelId, String requirement, UUID datasetId, List<String> passages,
                     int index, int count, List<String> earlier, Correction correction) {
        if (requirement != null) TaskConfigGraph.rejectSensitiveData(TextNode.valueOf(requirement));
        String instructions = PracticeAiRequirements.guide(instructions(), requirement, datasetId != null, count == 1);
        String profile = PracticeAiRequirements.profile(requirement, datasetId != null, count == 1);
        if ("words".equals(profile)) instructions += "\n请在解题指令中明确哪些原文字段必须逐字保留，不可简称。"
                + "每个样本提供完整的所需事实。若要求排除错误信息，让原文含明确作废的干扰项，排除词必须与其一致。";
        if ("branch".equals(profile)) instructions += "\n严格沿用教师要求的触发词和返回标签，不增加同义词或部门后缀。";
        if ("iteration".equals(profile)) instructions += "\n用文字说明数组格式，不举伪 JSON 示例。调整两组输入顺序，使输出数组各不相同。";
        if (profile != null && profile.startsWith("environment")) {
            instructions += "\n只给 1 条公开种子，variants 为 true。target 要与输入中的完整名称完全一致。每行使用不同的短名称。";
        }
        if ("pipeline".equals(profile)) instructions += "\n所有预期字段必须与模板逐字一致。优先采用直接拼接，不额外添加文字。";
        if ("branch_lines".equals(profile)) instructions += "\n每个用例的 input 写成至少两行的字符串数组，平台按原顺序用换行连接。";
        if ("json".equals(profile)) instructions += "\n在 outputFormat 和 instruction 中都写清字段名和缺失值。"
                + "只使用明确标注该字段的事实，不可由相似属性或职业经历推断。不要使用引号包围文字。";
        if ("llm".equals(profile) && requirement.contains("情感")) {
            instructions += "\n若需中性样例，只写某项客观规格或数量，例如杯子容量为350毫升。避开物流、包装、使用感受。";
        }
        var context = JsonNodeFactory.instance.objectNode();
        if (count > 1) {
            instructions += "\n本批共 " + count + " 题。仅输出第 " + index +
                    " 题。按教师列出主题的顺序出题，没有分题时从不同场景考察同一能力。不要重复已生成的题名、任务及输入。";
            earlier.forEach(context.putArray("已有题目")::add);
        }
        if (datasetId != null) {
            instructions += "\n教师已经选择共享资料。必须生成 knowledge 工作流，题目和期望答案应有资料依据。";
            passages.forEach(context.putArray("参考资料")::add);
        }
        TaskConfigGraph.rejectSensitiveData(context);
        var expected = correction == null ? null : correction.model();
        if (correction != null) {
            instructions += "\n校验反馈（仅修正格式，保持原需求）" + correction.feedback() +
                    "\n请按示例重新输出整个 JSON。不要在 workflow 里添加 input、output、参数绑定或未声明字段。";
        }
        var generated = generation.practicePlan(teacher, expected == null ? modelId : expected.id(), requirement,
                instructions, context.isEmpty() ? null : context.toString(), expected, profile);
        String step = "题面";
        try {
            var plan = generated.data();
            fields(plan, FIELDS, "AI 题目");
            TaskConfigGraph.rejectSensitiveData(plan);
            step = "资料";
            PracticeAiRequirements.apply(requirement, (ObjectNode) plan, passages, count == 1);
            step = "题面";
            PracticeAiRequirements.checkStatement(plan);
            TaskConfigImportService.require(datasetId == null || "knowledge".equals(plan.at("/workflow/kind").asText()),
                    "指定了知识库时需要检索工作流");
            TaskConfigImportService.require(!earlier.contains(plan.path("name").asText().strip()), "本批次已有同名题目");
            var task = JsonNodeFactory.instance.objectNode().put("schemaVersion", 1).put("mode", "workflow")
                    .put("name", requiredText(plan.path("name"), "题目名称", 255))
                    .put("description", requiredText(plan.path("description"), "题面", 30000))
                    .put("taskType", "流程编排");
            if (plan.has("difficulty")) task.set("difficulty", plan.get("difficulty"));
            if (plan.has("tags")) task.set("tags", plan.get("tags"));
            step = "参考工作流";
            String example = null;
            for (var item : plan.path("cases")) {
                if (item.path("public").asBoolean() && item.path("expected").isTextual()) {
                    example = item.path("expected").asText();
                    break;
                }
            }
            workflow.build(task, instructed(plan.path("workflow"), plan.path("outputFormat").asText(), example,
                    requirement), generated.model());
            String code = "AI-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase(Locale.ROOT);
            step = "判题用例";
            var tests = grading.build(plan, code, generated.model().id(), datasetId);
            if ("pipeline".equals(plan.at("/workflow/kind").asText())) {
                step = "模板";
                PracticeAiRequirements.checkTemplates(task.path("answerGraph"), plan.path("cases"));
            }
            // 不把原需求、模型原文或任何判题用例复制到学生可见的 testCases。
            return new Proposal(new PracticeTemplates.Package(task, tests), generated.model(), plan.path("workflow"));
        } catch (BusinessException invalid) {
            if (invalid.getCode() != 400) throw invalid;
            // 导入或编译报错可能带有原始输入、变量名或模型内容，不直接回显。
            String hint = switch (step) {
                case "资料" -> "按指定工作流出题。提取关键词应来自输入原文，引用应对应同一条款的编号和原文。";
                case "参考工作流" -> "tool".equals(generated.data().at("/workflow/kind").asText())
                        ? "工具工作流只支持 kind 和 tool 两个字段，工具名须来自教学工具目录。"
                        : "请使用支持的工作流结构，指令不得包含变量表达式。";
                case "判题用例" -> profile != null && profile.startsWith("environment")
                        ? "使用一个公开种子，variants 为 true。target 和第一行 key 必须相同，input 必须原样包含该名称且只含一个目标。"
                        : "请核对可见性、预期输出、数据类型和执行要求。";
                case "模板" -> "多字段答案和模板应逐字一致，核对每一处拼接词和空格。";
                default -> "请核对标题、完整题面、输入输出说明及出题需求。用「」标记文本，避免句子被截断。";
            };
            throw new InvalidPlan(generated.model(), "AI 生成的" + step + "未通过校验。" + hint);
        }
    }

    Repair repair(UUID teacher, String requirement, PlatformModelBinding model, JsonNode original,
                  GenericGradingConfig config, List<PracticeTrial.Answer> attempts) {
        var context = JsonNodeFactory.instance.objectNode().put("inputFormat", config.practice().inputFormat())
                .put("outputFormat", config.practice().outputFormat());
        context.set("workflow", original);
        var failures = context.putArray("failures");
        int publicExamples = 0;
        for (int i = 0; i < attempts.size(); i++) {
            var result = attempts.get(i).result();
            if (!"FAILED".equals(result.path("status").asText())) continue;
            var item = config.cases().get(i);
            var failure = failures.addObject();
            // 只提供少量公开样例的具体值。隐藏项不传原始输入、输出、评审理由或期望值。
            if (item.sample() != null && publicExamples < 3) {
                var inputs = failure.putObject("inputs");
                item.inputs().forEach((name, value) -> inputs.put(name, excerpt(value, 400 / item.inputs().size())));
                failure.put("expected", shortText(item.sample())).put("actual", shortText(result.path("output").asText("")));
                publicExamples++;
            }
            if (item.action() != null) failure.put("requiredAction", item.action());
            var checks = failure.putArray("checks");
            result.path("checks").forEach(check -> {
                if (!"FAILED".equals(check.path("status").asText())) return;
                // ai-2-1 之类的内部编号对模型没有诊断价值。仅暴露规则种类、输出名和平台行为代码。
                String code = check.path("code").asText("");
                String description = item.checks().stream().filter(rule -> rule.id().equals(code))
                        .map(rule -> rule.type().name() + (rule.output() == null ? "" : ":" + rule.output()))
                        .findFirst().orElse(code.matches("OJ:[a-zA-Z]+|GRAPH") ? code : "OTHER");
                checks.add(description);
                if (description.startsWith("JSON_EQUALS:")) {
                    item.checks().stream().filter(rule -> rule.id().equals(code)).findFirst().ifPresent(rule ->
                            failure.put("jsonDiagnostic", jsonDiagnostic(result.path("output"), rule.expected())));
                }
            });
        }
        TaskConfigGraph.rejectSensitiveData(context);
        TaskConfigImportService.require(!failures.isEmpty() && context.toString().length() <= 16000, "修正上下文不适用");
        String guide = "你是 Agent OJ 出题助手。保持传入 workflow 的 JSON 键和结构，不增加字段。" + """

                现在执行参考工作流修正。请分析失败检查，保留原题、数据、输入输出、参考工作流种类及教学要求。
                failures 给出失败的检查类型和输出字段，公开用例可附带截断的输入、期望和实际结果。不要猜测隐藏数据。
                只允许修改 workflow，禁止枚举答案或要求改动任何检查。只返回 {"analysis":"简述原因和修复方式","workflow":{...}}。
                若错误来自题目本身、无法修复或缺少依据，请只返回 {"analysis":"说明需要教师复核的原因"}。
                """;
        String contract = Set.of("llm", "dialogue", "knowledge").contains(original.path("kind").asText())
                ? "repair_prompt" : null;
        var reply = generation.practicePlan(teacher, model.id(), requirement, guide, context.toString(), model, contract).data();
        fields(reply, Set.of("analysis", "workflow"), "AI 修正");
        TaskConfigGraph.rejectSensitiveData(reply);
        String analysis = requiredText(reply.path("analysis"), "修正说明", 1000);
        if (!reply.has("workflow") || original.equals(reply.get("workflow"))) return new Repair(analysis, null);
        var replacement = reply.path("workflow");
        TaskConfigImportService.require(original.path("kind").equals(replacement.path("kind"))
                && original.path("inputs").equals(replacement.path("inputs"))
                && original.path("outputs").equals(replacement.path("outputs")), "参考工作流的解题类型和接口不可修改");
        var task = JsonNodeFactory.instance.objectNode();
        var example = config.cases().stream().filter(c -> c.sample() != null).findFirst().map(c -> c.sample()).orElse(null);
        workflow.build(task, instructed(replacement, config.practice().outputFormat(), example, requirement), model);
        return new Repair(analysis, (ObjectNode) task.get("answerGraph"));
    }

    // 只反馈失败类别，不将隐藏样例的键、值或解析异常写入修正请求。
    private static String jsonDiagnostic(JsonNode raw, JsonNode expected) {
        try {
            JsonNode actual = raw.isTextual() ? JSON_READER.readTree(raw.textValue()) : raw;
            if (expected == null || actual == null || actual.getNodeType() != expected.getNodeType()) return "JSON 顶层类型不符";
            if (actual.isObject()) {
                var names = actual.fieldNames();
                while (names.hasNext()) if (!expected.has(names.next())) return "JSON 键名不符";
                if (actual.size() != expected.size()) return "JSON 字段数量不符";
                return "JSON 键名正确，字段值不符。检查证据、缺失值和类型。";
            }
            return "JSON 数组内容或顺序不符";
        } catch (IOException malformed) {
            return "输出无法解析为单个 JSON 值";
        }
    }

    private static final com.fasterxml.jackson.databind.ObjectReader JSON_READER =
            new com.fasterxml.jackson.databind.ObjectMapper().reader()
                    .with(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .with(com.fasterxml.jackson.core.JsonParser.Feature.STRICT_DUPLICATE_DETECTION);

    // 题面和解题指令分开生成，模型易漏掉 JSON 键名或引用格式。只补入公开要求，原计划留作修正输入。
    private static JsonNode instructed(JsonNode spec, String format, String example, String requirement) {
        String kind = spec.path("kind").asText();
        if (!Set.of("llm", "knowledge", "dialogue", "agent").contains(kind)
                || !spec.path("instruction").isTextual() || spec.path("instruction").asText().isBlank()
                || format == null || format.isBlank()) return spec;
        String extra = "\n严格遵守输出格式：" + PracticeAiRequirements.sentence(format) + "仅输出所需内容，保留原文中必要的完整名称和时间。";
        if ("llm".equals(kind) && requirement.matches("(?s).*(提取|抽取).*")) {
            extra += "\n逐个字段查找直接证据，严格区分相似概念。不得从职业、经历或技能猜测教育信息。"
                    + "只有明确说明该字段的原文才可作为值。无直接证据时遵守缺失值约定。";
        }
        if ("agent".equals(kind)) {
            extra += "\n上述输出格式仅适用于 final 的 text 字段。中间步骤严格按工具协议提交 JSON，每次只请求一个工具，"
                    + "按工具声明的参数名填写，不能重复相同调用。";
            if (spec.path("tools").size() == 2
                    && Set.of("travel.weather", "travel.hours").contains(spec.at("/tools/0").asText())
                    && Set.of("travel.weather", "travel.hours").contains(spec.at("/tools/1").asText())) {
                extra += "\n先调用 travel.weather，参数 text 填城市名。从观察中提取「推荐」后的场馆名，"
                        + "调用 travel.hours，参数 text 只填场馆名。第二次观察后直接提交 final。";
            }
        }
        if ("dialogue".equals(kind)) {
            extra += "\n追问时按对话历史直接给出结果，不要复述问题，不要问候或另起说明。";
        }
        if (("knowledge".equals(kind) || "dialogue".equals(kind)) && example != null && example.length() <= 120) {
            extra += "\n公开样例仅示范排版：" + example + "。保持字形、间隔和括号一致，按本次问题和资料替换内容与编号。";
        }
        String instruction = spec.path("instruction").asText() + extra;
        if (instruction.length() > 4000 || extra.contains("{{") || extra.contains("{%") || extra.contains("{#")
                || extra.indexOf(0) >= 0) return spec;
        return ((ObjectNode) spec.deepCopy()).put("instruction", instruction);
    }

    private static String shortText(String text) {
        return excerpt(text, 400);
    }

    private static String excerpt(String text, int limit) {
        if (text.length() <= limit) return text;
        int end = Character.isHighSurrogate(text.charAt(limit - 1)) ? limit - 1 : limit;
        return text.substring(0, end) + "…";
    }

    private String instructions() {
        try {
            return prompt.getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new BusinessException(503, "AI 出题模板暂不可用，请联系管理员。");
        }
    }
}
