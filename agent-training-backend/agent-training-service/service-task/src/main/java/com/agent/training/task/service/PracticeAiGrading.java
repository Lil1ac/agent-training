package com.agent.training.task.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static com.agent.training.task.service.TaskConfigImportService.require;
import static com.agent.training.task.service.TaskConfigImportService.requiredText;

/** AI 只描述用例和目标，平台负责构造检查项、分配标识和绑定评分模型。 */
@Component
public class PracticeAiGrading {
    private static final com.fasterxml.jackson.databind.ObjectMapper JSON = new com.fasterxml.jackson.databind.ObjectMapper();
    private static final Set<String> CASE_FIELDS = Set.of("name", "input", "inputs", "public", "expected", "mode", "action");

    public ObjectNode build(JsonNode plan, String code, UUID modelId) {
        return build(plan, code, modelId, null);
    }

    ObjectNode build(JsonNode plan, String code, UUID modelId, UUID datasetId) {
        JsonNode cases = plan.path("cases");
        require(cases.isArray() && !cases.isEmpty() && cases.size() <= 12, "题库需要 2 至 12 个用例");
        ObjectNode config = JsonNodeFactory.instance.objectNode().put("enabled", true);
        if ("knowledge".equals(plan.at("/workflow/kind").asText())) {
            require(datasetId != null, "知识问答需要教师选择判题共享知识库");
            config.put("datasetId", datasetId.toString());
        }
        // practice 会公开给学生。禁止将计划原文、私有用例、参考工作流或评审标准合入题面。
        ObjectNode settings = config.putObject("practice").put("code", code)
                .put("inputFormat", requiredText(plan.path("inputFormat"), "输入说明", 2000))
                .put("outputFormat", requiredText(plan.path("outputFormat"), "输出说明", 2000));
        if (plan.has("limits")) {
            var limits = plan.path("limits");
            TaskConfigImportService.fields(limits, Set.of("maxSteps", "maxModels", "maxTools", "maxMillis", "maxTokens"),
                    "资源上限");
            limits.fields().forEachRemaining(entry -> {
                require(entry.getValue().isIntegralNumber(), "资源上限必须为整数");
                settings.set(entry.getKey(), entry.getValue());
            });
        }
        ArrayNode hints = settings.putArray("hints");
        if (plan.has("hints")) {
            JsonNode raw = plan.get("hints");
            require(raw.isArray() && raw.size() <= 8, "提示须为最多 8 项的数组");
            for (JsonNode hint : raw) hints.add(requiredText(hint, "解题提示", 1000));
        }

        ArrayNode tests = config.putArray("cases");
        for (JsonNode source : cases) {
            if ("environment".equals(source.path("mode").asText())) {
                for (var generated : PracticeScenarios.generate(source)) {
                    require(generated.action() == null || compatible(plan.path("workflow"), generated.action()),
                            "用例行为要求与参考工作流不符");
                    tests.add(JSON.<JsonNode>valueToTree(generated));
                }
                continue;
            }
            ObjectNode test = tests.addObject();
            compileCase(source, test, tests.size(), plan.path("workflow"));
            if ("semantic".equals(source.path("mode").textValue())) {
                require(modelId != null, "语义评审需要平台评分模型");
                config.put("judgeModelId", modelId.toString());
            }
        }
        // 与手动保存共用可见性、输入与名称去重、动作格式及规则上限校验。
        GenericGradingDraft.validate(config);
        return config;
    }

    private static void compileCase(JsonNode source, ObjectNode test, int index, JsonNode workflow) {
        String mode = source.path("mode").asText("");
        String kind = workflow.path("kind").asText();
        if ("live".equals(kind)) {
            liveCase(source, test, index, workflow.path("source").asText());
            return;
        }
        require(Set.of("text", "json", "words", "semantic", "outputs", "citation").contains(mode), "用例判定方式无效");
        require(!"citation".equals(mode) || "knowledge".equals(kind), "引用判分需要知识检索");
        // 错误文案不回显模型返回的未知字段名，字段名也可能包含私有用例内容。
        source.fieldNames().forEachRemaining(key -> require(CASE_FIELDS.contains(key)
                || "dialogue".equals(kind) && "dialogue".equals(key)
                || "citation".equals(mode) && ("reference".equals(key) || "citation".equals(key))
                || "words".equals(mode) && ("include".equals(key) || "exclude".equals(key))
                || "semantic".equals(mode) && "criterion".equals(key), "用例包含不适用的字段"));
        require(source.path("public").isBoolean(), "用例须明确是否公开");
        boolean visible = source.get("public").booleanValue();
        test.put("name", requiredText(source.path("name"), "用例名称", 80));
        // 输入的首尾空格可能正是练习的一部分，例如去除文本空白。
        boolean pipeline = "pipeline".equals(workflow.path("kind").asText());
        if (pipeline) {
            var inputs = source.path("inputs");
            require(!source.has("input") && inputs.isObject() && inputs.size() == workflow.path("inputs").size(),
                    "多步用例需要完整的输入字段");
            for (var field : workflow.path("inputs")) validateInput(inputs.path(field.asText()));
            test.set("inputs", inputs.deepCopy());
            require("outputs".equals(mode) || workflow.path("outputs").size() == 1 && workflow.path("outputs").has("answer"),
                    "多个输出需要分别设置标准答案");
        } else {
            require(!source.has("inputs") && !"outputs".equals(mode), "当前工作流只接收一个输入和输出");
            validateInput(source.path("input"));
            test.putObject("inputs").put("question", source.get("input").textValue());
        }
        if ("dialogue".equals(kind)) {
            var turns = source.path("dialogue");
            require(turns.isArray() && !turns.isEmpty() && turns.size() <= 4, "多轮对话需要一至四条历史输入");
            // 交给通用草稿校验每轮的字段。运行时历史回复来自实际模型。
            test.set("dialogue", turns.deepCopy());
        }
        String requiredAction = switch (kind) {
            case "team" -> "teamwork";
            case "extract" -> "parameter-extractor";
            case "knowledge" -> "knowledge-retrieval";
            default -> null;
        };
        if (requiredAction != null) {
            require(!source.has("action") || requiredAction.equals(source.path("action").asText()), "行为要求与工作流不符");
            test.put("action", requiredAction);
            if ("team".equals(kind)) test.put("exactTools", 0);
        } else if (source.has("action")) {
            String action = requiredText(source.get("action"), "行为要求", 80);
            require(compatible(workflow, action), "用例行为要求与参考工作流不符");
            test.put("action", action);
        }
        ArrayNode checks = test.putArray("checks");
        JsonNode expected = source.path("expected");
        if ("outputs".equals(mode)) {
            var outputs = workflow.path("outputs");
            require(expected.isObject() && expected.size() == outputs.size(), "请提供所有输出的标准答案");
            outputs.fieldNames().forEachRemaining(key -> {
                var value = expected.path(key);
                validateInput(value);
                check(checks, index, "EQUALS", "核对 " + key).put("output", key).put("expected", value.textValue());
            });
            if (visible) test.put("sample", expected.toString());
            return;
        }
        if ("json".equals(mode)) {
            require(expected.isContainerNode(), "JSON 答案须为对象或数组");
            validateJsonNumbers(expected);
            check(checks, index, "JSON_EQUALS", "JSON 结构与值")
                    .put("outputFormat", "JSON").set("expected", expected.deepCopy());
            if (visible) test.put("sample", expected.toString());
            return;
        }

        String answer = expected.textValue();
        require(answer != null && !answer.isBlank() && answer.length() <= 4000, "期望答案须为 1 至 4000 字的文本");
        if (visible) {
            // 原有草稿协议保存公开 sample 时会 strip，禁止展示与实际评分不一致。
            require(answer.equals(answer.strip()), "公开答案请勿带首尾空白");
            test.put("sample", answer);
        }
        switch (mode) {
            case "citation" -> {
                String quote = requiredText(source.path("reference"), "引用原文", 800);
                String citation = requiredText(source.path("citation"), "引用编号", 32);
                require(answer.contains("[" + citation + "]"), "参考答案需要引用资料编号");
                check(checks, index, "EQUALS", "核对完整回答").put("expected", answer);
                var retrieved = check(checks, index, "RETRIEVED", "核对召回原文");
                retrieved.remove(java.util.List.of("output", "outputFormat"));
                retrieved.put("retrievalNodeId", "search").put("referenceText", quote);
                check(checks, index, "CITATION", "核对引用编号及原文").put("retrievalNodeId", "search")
                        .put("referenceText", quote).put("citation", citation);
            }
            case "text" -> check(checks, index, "EQUALS", "文本相等").put("expected", answer);
            case "semantic" -> check(checks, index, "SEMANTIC", "语义评审")
                    .put("criterion", requiredText(source.path("criterion"), "评审标准", 1000))
                    .put("referenceText", requiredText(expected, "评审参考答案", 2000));
            case "words" -> {
                Set<String> seen = new HashSet<>();
                keywords(source.path("include"), true, answer, checks, index, seen);
                if (source.has("exclude")) keywords(source.get("exclude"), false, answer, checks, index, seen);
            }
        }
    }

    private static void liveCase(JsonNode source, ObjectNode test, int index, String group) {
        TaskConfigImportService.fields(source, Set.of("name", "input", "public", "mode", "tool"), "实时查询");
        require("live".equals(source.path("mode").asText()) && source.path("public").isBoolean(),
                "实时题必须依据本次查询结果判题");
        var tool = source.path("tool").asText();
        require(switch (group) {
            case "paper" -> "paper.title".equals(tool);
            case "sun" -> Set.of("sun.rise", "sun.set").contains(tool);
            case "geo" -> Set.of("geo.locate", "geo.weather").contains(tool);
            default -> false;
        }, "查询目标与工作流不符");
        validateInput(source.path("input"));
        test.put("name", requiredText(source.path("name"), "用例名称", 80));
        test.putObject("inputs").put("question", source.path("input").asText());
        boolean chained = "geo.weather".equals(tool);
        test.put("action", chained ? "tools:geo.locate,geo.weather" : "tool:" + tool).put("exactTools", chained ? 2 : 1);
        check(test.putArray("checks"), index, "LIVE_RESULT", "核对实际查询回执").put("expected", tool);
        // 公开样例只说明作答格式。预报和题名只能来自执行时的受信回执。
        if (source.path("public").asBoolean()) test.put("sample", switch (tool) {
            case "paper.title" -> "以本次查询的题名为准，未收录时回答“查无记录”";
            case "geo.locate" -> "以本次定位返回的纬度,经度为准";
            case "geo.weather" -> "以本次预报返回的天气词为准";
            default -> "以本次查询的时间为准，格式为 HH:mm";
        });
    }

    private static void validateInput(JsonNode input) {
        require(input.isTextual() && !input.textValue().isBlank() && input.textValue().length() <= 4000,
                "用例字段须为 1 至 4000 字的文本");
    }

    // 页面会把检查项带回 Lab 试评，拒绝浏览器往返时会丢失精度的编号等整数。
    private static void validateJsonNumbers(JsonNode value) {
        if (value.isNumber()) {
            double number = value.doubleValue();
            require(Double.isFinite(number) && Math.abs(number) <= 9_007_199_254_740_991L,
                    "超出精度限制的数值请使用字符串");
        } else if (value.isContainerNode()) {
            value.forEach(PracticeAiGrading::validateJsonNumbers);
        }
    }

    private static void keywords(JsonNode words, boolean include, String answer, ArrayNode checks,
                                 int index, Set<String> seen) {
        require(words.isArray() && (!include || !words.isEmpty()) && checks.size() + words.size() <= 12,
                "至少需要一个必含词，必含词和排除词总共不超过 12 个");
        int ordinal = 0;
        for (JsonNode raw : words) {
            String word = requiredText(raw, "关键词", 4000);
            require(seen.add(word) && answer.contains(word) == include, "关键词重复或与期望答案不符");
            check(checks, index, include ? "CONTAINS" : "EXCLUDES",
                    (include ? "包含关键词 " : "排除关键词 ") + ++ordinal).put("expected", word);
        }
    }

    private static ObjectNode check(ArrayNode checks, int index, String type, String label) {
        String id = "ai-" + index + "-" + (checks.size() + 1);
        return checks.addObject().put("id", id).put("label", label).put("type", type)
                .put("output", "answer").put("outputFormat", "TEXT");
    }

    /** 这里只排除参考图不可能执行的动作，实际调用与顺序仍由 Lab 根据运行证据核验。 */
    private static boolean compatible(JsonNode workflow, String action) {
        return switch (workflow.path("kind").asText("").strip()) {
            case "knowledge" -> Set.of("knowledge-retrieval", "no-tool").contains(action);
            case "iteration" -> Set.of("iteration", "any-tool", "tool:survey.split").contains(action);
            case "loop" -> "loop".equals(action) || (workflow.has("instruction") ? "no-tool".equals(action)
                    : Set.of("any-tool", "tool:writing.proofread").contains(action));
            case "pipeline" -> {
                var tools = new java.util.ArrayList<String>();
                workflow.path("steps").forEach(step -> {
                    if ("tool".equals(step.path("kind").asText())) tools.add(step.path("tool").asText());
                });
                yield tools.isEmpty() ? "no-tool".equals(action) : "any-tool".equals(action)
                        || action.startsWith("tool:") && tools.contains(action.substring(5))
                        || action.equals("tools:" + String.join(",", tools));
            }
            case "llm", "template" -> "no-tool".equals(action);
            case "branch" -> "no-tool".equals(action) || "if-else".equals(action);
            case "tool" -> "any-tool".equals(action) || action.equals("tool:" + workflow.path("tool").asText().strip());
            case "agent" -> {
                if (Set.of("agent", "any-tool", "no-tool").contains(action)) yield true;
                Set<String> allowed = new HashSet<>();
                workflow.path("tools").forEach(tool -> allowed.add(tool.asText().strip()));
                if (action.startsWith("tool:")) yield allowed.contains(action.substring(5));
                if (!action.startsWith("tools:")) yield false;
                String[] sequence = action.substring(6).split(",", -1);
                // 最后一轮留给 Agent 输出答案。
                yield sequence.length >= 2 && sequence.length < PracticeAiWorkflow.AGENT_STEPS
                        && Arrays.stream(sequence).allMatch(allowed::contains);
            }
            default -> false;
        };
    }
}
