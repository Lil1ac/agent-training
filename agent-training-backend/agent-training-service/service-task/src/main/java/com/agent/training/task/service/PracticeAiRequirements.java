package com.agent.training.task.service;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.workflow.plan.WorkflowCompiler;
import com.agent.training.common.workflow.plan.WorkflowPlan;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import static com.agent.training.task.service.TaskConfigImportService.require;

/** 核对教师明示的上限和可以从原文核实的事实，不能用模型给自己的答案充当依据。 */
final class PracticeAiRequirements {
    private PracticeAiRequirements() {}

    /** 只裁剪给出题模型的协议示例，不改变运行时判题。批次或否定语句时提供完整版。 */
    static String guide(String original, String requirement, boolean dataset, boolean single) {
        String topic = dataset ? "knowledge" : single ? focus(requirement) : "";
        if (topic.isEmpty()) return original;
        var parts = original.replace("\r\n", "\n").split("(?m)^## ");
        for (int i = 1; i < parts.length; i++) {
            if (parts[i].stripLeading().startsWith(topic + "\n")) {
                return parts[0] + "本题优先使用下列协议，严格按照示例的键名填写。\n" + parts[i];
            }
        }
        return original;
    }

    static String profile(String requirement, boolean dataset, boolean single) {
        if (requirement == null) return null;
        if (dataset) return requirement.contains("引用") ? "citation" : "knowledge";
        if (!single) return null;
        String topic = focus(requirement);
        if (topic.isEmpty()) return null;
        if ("branch".equals(topic) && requirement.contains("多行")) return "branch_lines";
        if ("environment".equals(topic)) {
            if (requirement.matches("(?s).*(预约会议室|会议室预约).*")) return "environment_room";
            if (requirement.matches("(?s).*(取消订单|订单取消).*")) return "environment_order";
            if (requirement.matches("(?s).*(馆藏|库存).*")) return "environment_stock";
            if (requirement.matches("(?s).*(模拟天气|天气.*场馆).*")) return "environment_travel";
            if (requirement.matches("(?s).*(查表|地点表|查询表).*")) return "environment_lookup";
        }
        if ("dialogue".equals(topic) && requirement.matches("(?s).*(前置回答|历史回复|每轮回复|每轮答复).*")) return null;
        if ("llm".equals(topic)) {
            if (requirement.contains("语义")) return "semantic";
            if (requirement.toLowerCase(java.util.Locale.ROOT).contains("json")) return "json";
            if (requirement.contains("关键词")) return "words";
            if (requirement.contains("摘要") || requirement.contains("总结")) return null;
        }
        return topic;
    }

    private static String focus(String requirement) {
        if (requirement == null) return "";
        String text = requirement.toLowerCase(java.util.Locale.ROOT).replaceAll("\\s+", "");
        if (text.matches(".*(无需|不需要|不要使用|禁止|不使用|不用|无需使用).*")) return "";
        if (text.matches(".*(双智能体|双agent|两个agent|两个智能体|多智能体协作).*")) return "team";
        if (text.matches(".*(多轮对话|历史对话|对话历史|对话记忆).*")) return "dialogue";
        if (text.matches(".*(参数提取节点|参数提取器|parameter-extractor).*")) return "extract";
        if (text.matches(".*(日出|日落|明天天气|坐标查天气|实时天气|论文题名|论文标题|paper\\.title|crossref).*")
                && !text.contains("模拟")) return "live";
        if (text.matches(".*(多步工作流|多输入|多输出|多个输出|逐字段|流水线).*")) return "pipeline";
        if (text.matches(".*(迭代|逐项处理|逐条分类).*")) return "iteration";
        if (text.matches(".*(循环|逐处审校).*")) return "loop";
        if (text.matches(".*(条件分支|按关键词分流).*")) return "branch";
        if (text.matches(".*(馆藏|库存|预约会议室|会议室预约|取消订单|订单取消|模拟环境|动态数据|场馆|查表|数据变化|模拟天气|模拟的).*")) return "environment";
        if (text.matches(".*(模板|固定前缀|固定后缀).*")) return "template";
        if (text.matches(".*(智能体|工具|agent|检索|知识库).*")) return "";
        if (text.matches(".*(情感|分类|简历|json|摘要|通知|关键词|语义评审|大语言模型|总结|提取).*")) return "llm";
        return "";
    }

    private static final String CAP = "(?:上限(?:为|是|[:：])?|最多(?:调用|使用)?|不超过|至多|≤|<=)";
    // 只识别明确的公共缺失值约定，不能把整条教师指令复制到学生题面。
    private static final Pattern MISSING = Pattern.compile(
            "(?:缺失|缺少|未提供)(?:字段|信息)?(?:时|则)?\\s*(?:填(?:写)?|写|返回|输出|用)\\s*[“「\"]?(未知|未提供|不详|无|未填写|暂无|缺失|N/A)[”」\"]?(?=[\\s。，,；;！]|$)");
    private static final String NUMBER = "(?<![.\\d])([0-9]{1,9})(?![.\\d万千百])";
    // 约束解码可能把正文里的第一个双引号当成字段结束。仅拦截明显悬空的谓语，允许短标题和无句号的完整说明。
    private static final Pattern UNFINISHED = Pattern.compile(
            "(?:中包含|若包含|是否包含|必须包含|从中提取|只输出|仅输出|(?:字段值|则|对应字段值)填写|[，,]回答|格式为|应返回|则输出|[，,：:])$");

    static void checkStatement(JsonNode plan) {
        for (String field : List.of("description", "inputFormat", "outputFormat")) {
            String value = plan.path(field).asText().stripTrailing();
            require(!UNFINISHED.matcher(value).find(), "请补全题意和输出说明");
        }
    }
    private static final Map<String, Pattern> LIMITS = Map.of(
            "maxModels", cap("(?:模型|llm)(?:调用)?(?:次数)?"),
            "maxTools", cap("工具(?:调用)?(?:次数)?"),
            "maxTokens", cap("tokens?(?:总量|消耗)?"),
            "maxSteps", cap("(?:执行)?步数"));

    private static Pattern cap(String unit) {
        return Pattern.compile("(?:" + unit + CAP + NUMBER + "|" + CAP + NUMBER + "(?:次|个)?" + unit + ")",
                Pattern.CASE_INSENSITIVE);
    }

    static void apply(String requirement, ObjectNode plan, List<String> passages, boolean single) {
        // 多题需求可能逐题指定不同上限。只有单题的明确整数上限可以直接覆盖生成配置。
        if (single && (!plan.has("limits") || plan.path("limits").isObject())) {
            String text = requirement.replaceAll("[ \\t]+", "");
            LIMITS.forEach((key, pattern) -> {
                var matcher = pattern.matcher(text);
                if (!matcher.find()) return;
                int n = Integer.parseInt(matcher.group(1) != null ? matcher.group(1) : matcher.group(2));
                if (!matcher.find()) plan.withObject("/limits").put(key, n);
            });
        }
        String kind = plan.at("/workflow/kind").asText();
        if (single && "llm".equals(kind) && plan.path("outputFormat").isTextual()
                && plan.at("/cases/0/mode").asText().equals("json")) {
            var missing = MISSING.matcher(requirement);
            String format = plan.path("outputFormat").asText();
            if (missing.find() && !format.isBlank() && !format.contains(missing.group(1))) {
                String value = missing.group(1);
                if (!missing.find()) plan.put("outputFormat", sentence(format) + "缺失字段必须填字符串「" + value + "」。");
            }
        }
        String requested = single && passages.isEmpty() ? focus(requirement) : "";
        if (java.util.Set.of("dialogue", "team", "extract").contains(requested)) {
            require(kind.equals(requested), "不能用单轮问答代替教师指定的能力");
        }
        require(!"live".equals(kind) || !single || "live".equals(requested), "实时查询需要明确的公开数据需求");
        if ("live".equals(kind)) liveInstructions(plan);
        boolean verbatim = "llm".equals(kind) && requirement.matches("(?s).*(压缩|摘录|原文提取|原文关键词|原样保留).*");
        boolean compression = single && verbatim && requirement.contains("压缩") && "words".equals(plan.at("/cases/0/mode").asText());
        if (compression && plan.path("outputFormat").isTextual() && !plan.path("outputFormat").asText().isBlank()) {
            plan.put("outputFormat", sentence(plan.path("outputFormat").asText()) + "仅保留本条原文的信息，不复述全文，不混入其他样例的特有词。");
        }
        // 将教师明确要求的学习目标编译成已有动作检查，其他题目保留自由解法。
        boolean process = !requested.isEmpty() && requirement.matches("(?s).*(必须|核验|考察|要求实际|验证).*");
        for (var test : plan.path("cases")) {
            String mode = test.path("mode").asText();
            if ("branch".equals(requested) && requirement.contains("多行") && test instanceof ObjectNode item) {
                // 通过结构化行传递多行正文，不猜测换行位置，也不把用户输入当作转义表达式。
                if (item.path("input").isArray()) {
                    var lines = new java.util.StringJoiner("\n");
                    for (var line : item.path("input")) {
                        require(line.isTextual(), "正文行必须是文本");
                        lines.add(line.textValue());
                    }
                    item.put("input", lines.toString());
                }
                require(item.path("input").asText().lines().filter(s -> !s.isBlank()).count() >= 2, "请提供多行正文");
            }
            if (process && test instanceof ObjectNode item) {
                if (kind.equals(requested) && java.util.Set.of("branch", "iteration", "loop").contains(kind)) {
                    item.put("action", "branch".equals(kind) ? "if-else" : kind);
                }
                if ("environment".equals(mode) && item.path("scenario") instanceof ObjectNode scene
                        && requirement.matches("(?s).*(工具目标|查询目标|工具关联|工具调用|实际调用).*")) {
                    scene.put("evidence", true);
                }
            }
            if (verbatim && "words".equals(mode)) {
                for (var word : test.path("include")) {
                    require(word.isTextual() && !word.asText().isBlank() && test.path("input").asText().contains(word.asText()),
                            "必含关键词应出现在输入原文中");
                }
                if (compression && test instanceof ObjectNode item) excludeCopies(plan.path("cases"), item);
            }
            if ("citation".equals(mode)) {
                String marker = "[" + test.path("citation").asText() + "]";
                String quote = test.path("reference").asText();
                require(!quote.isBlank() && passages.stream().anyMatch(p -> containsQuote(p, marker, quote)),
                        "引用编号和原文必须来自同一条共享资料");
            }
        }
    }

    static String sentence(String value) {
        String text = value.stripTrailing();
        return text.isEmpty() || "。！？.!?".indexOf(text.charAt(text.length() - 1)) >= 0 ? text : text + "。";
    }

    // 实时工作流的问法和输出受工具回执约束。只给地名会让参考 Agent 无法分辨是查坐标还是预报。
    private static void liveInstructions(ObjectNode plan) {
        String group = plan.at("/workflow/source").asText();
        if (!"geo".equals(group) && !"sun".equals(group)) return;
        for (var item : plan.path("cases")) {
            if (!(item instanceof ObjectNode test)) continue;
            String question = test.path("input").asText().strip();
            String subject = switch (test.path("tool").asText()) {
                case "geo.weather" -> "明天天气如何？";
                case "geo.locate" -> "的坐标是多少？";
                case "sun.rise" -> "明天日出是几点？";
                case "sun.set" -> "明天日落是几点？";
                default -> "";
            };
            if (question.matches("(杭州|南京|苏州|上海|北京|广州)市?")) test.put("input", question + subject);
        }
        if ("geo".equals(group)) {
            plan.put("description", "根据提问定位指定城市。只问坐标时直接返回经纬度。"
                    + "查询明天天气时，将定位结果原样交给预报工具，只返回预报中的天气词。");
            plan.put("inputFormat", "包含城市名称和所查内容的提问。");
            plan.put("outputFormat", "坐标题输出纬度,经度，保留原精度。天气题只输出天气词，不附坐标或说明。");
        } else {
            plan.put("description", "按提问中的城市和日出或日落类型，查询并返回明天的对应时间。");
            plan.put("inputFormat", "包含城市名称和日出或日落类型的提问。");
            plan.put("outputFormat", "只输出 HH:mm 格式的时间，保留前导零。");
        }
    }

    // 仅用于原文压缩。先保留教师要求的关键词，再用剩余检查额度防止复述和跨样例拼接。
    // 只允许从公开向隐藏单向引用，不能让学生通过公开用例猜到隐藏词表。
    private static void excludeCopies(JsonNode cases, ObjectNode item) {
        if (item.has("exclude") && !item.path("exclude").isArray()) return;
        String input = item.path("input").asText().strip();
        String answer = item.path("expected").asText();
        var exclude = item.withArray("exclude");
        var include = item.path("include");
        var source = com.fasterxml.jackson.databind.node.TextNode.valueOf(input);
        if (input.length() > answer.length() && !hasValue(exclude, source) && !hasValue(include, source)
                && include.size() + exclude.size() < 12) exclude.add(input);
        if (item.path("public").asBoolean()) return;
        for (var sample : cases) {
            if (!sample.path("public").asBoolean() || !"words".equals(sample.path("mode").asText())) continue;
            for (var word : sample.path("include")) {
                String text = word.asText();
                if (text.length() >= 3 && !input.contains(text) && !answer.contains(text)
                        && !hasValue(exclude, word) && include.size() + exclude.size() < 12) {
                    exclude.add(text);
                    return;
                }
            }
        }
    }

    private static boolean hasValue(JsonNode array, JsonNode target) {
        for (var entry : array) if (target.equals(entry)) return true;
        return false;
    }

    // 用引擎自身的变量引用和模板表达式核对互相依赖的标准答案，不运行模型或工具，不改写期望值。
    static void checkTemplates(JsonNode graph, JsonNode cases) {
        try {
            var plan = WorkflowCompiler.compile(graph);
            var steps = plan.steps();
            if (!(steps.get(steps.size() - 1).operation() instanceof WorkflowPlan.End end)) return;
            for (var item : cases) {
                if (!"outputs".equals(item.path("mode").asText())) continue;
                Map<String, JsonNode> known = new java.util.HashMap<>();
                known.put(steps.get(0).id(), plan.bind(item.path("inputs")));
                end.outputs().forEach((name, ref) -> {
                    var fields = (ObjectNode) known.computeIfAbsent(ref.node(), id -> JsonNodeFactory.instance.objectNode());
                    var value = item.path("expected").path(name);
                    require(!fields.has(ref.field()) || fields.get(ref.field()).equals(value), "同一输出的标准答案不一致");
                    fields.set(ref.field(), value);
                });
                for (var step : steps) {
                    if (!(step.operation() instanceof WorkflowPlan.Template template) || !known.containsKey(step.id())) continue;
                    if (template.body().parts().stream().anyMatch(part -> part.reference() != null
                            && !known.containsKey(part.reference().node()))) continue;
                    require(template.body().render(known).equals(known.get(step.id()).path("output").asText()),
                            "模板与多字段期望输出不一致");
                }
            }
        } catch (IllegalArgumentException invalid) {
            throw new BusinessException("bad_request", "模板与输入字段不匹配");
        }
    }

    private static boolean containsQuote(String passage, String marker, String quote) {
        int from = passage.indexOf(marker);
        if (from < 0) return false;
        var next = Pattern.compile("\\[[A-Z][A-Z0-9_]*-[A-Z0-9_-]+]").matcher(passage);
        int end = next.find(from + marker.length()) ? next.start() : passage.length();
        return passage.substring(from, end).contains(quote);
    }
}
