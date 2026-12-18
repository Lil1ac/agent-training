package com.agent.training.task.service;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.model.dto.PlatformModelBinding;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import static com.agent.training.task.service.TaskConfigImportService.fields;
import static com.agent.training.task.service.TaskConfigImportService.require;
import static com.agent.training.task.service.TaskConfigImportService.requiredText;

/** AI 只选解题方式和教学内容。图的节点、连线、变量引用和平台模型均由服务端构造。 */
@Component
public class PracticeAiWorkflow {
    static final int AGENT_STEPS = 4;
    private static final String QUESTION = "{{#start.question#}}";
    // 直接调用只允许一个 text 入参且能返回 text 的工具。其他内置工具需由 Agent 填写参数。
    private static final Set<String> TEXT_TOOLS = Set.of("library.stock", "library.policy", "campus.rules",
            "travel.weather", "travel.hours", "writing.proofread", "text.trim", "data.lookup",
            "room.status", "room.book", "order.status", "order.cancel");
    private static final Set<String> EXTRA_AGENT_TOOLS = Set.of("text.length", "math.calculate", "survey.split",
            "text.split", "text.join");

    public void build(ObjectNode task, JsonNode workflow, PlatformModelBinding model) {
        require(workflow != null && workflow.isObject(), "请提供参考工作流");
        TaskConfigGraph.rejectSensitiveData(workflow);
        String kind = requiredText(workflow.path("kind"), "解题方式", 16);
        // 起始图只保留相同的技术结构，提示词、工具名和分支答案均从固定占位内容重新构造。
        var reference = new Graph();
        var starter = new Graph();
        switch (kind) {
            case "live" -> {
                fields(workflow, Set.of("kind", "source"), "实时查询");
                // 只取已审查的工具绑定和参数链。模型不能指定远端地址或伪造实时答案。
                String code = switch (workflow.path("source").asText()) {
                    case "paper" -> "A1003";
                    case "sun" -> "A1005";
                    case "geo" -> "A1008";
                    default -> throw new BusinessException("bad_task_config", "请选择论文题名、日出日落或定位预报");
                };
                requireModel(model);
                var source = PracticeTemplates.materialize(new PracticeTemplates.Create(code,
                        model.provider(), model.model(), null), JSON).task();
                task.set("answerGraph", source.get("answerGraph"));
                task.set("templateGraph", source.get("templateGraph"));
                return;
            }
            case "extract" -> {
                fields(workflow, Set.of("kind", "instruction", "fields", "separator"), "参数提取");
                requireModel(model);
                reference.extract(workflow, model, true);
                starter.extract(workflow, model, false);
            }
            case "team" -> {
                fields(workflow, Set.of("kind", "first", "second"), "双智能体协作");
                requireModel(model);
                reference.team(model, literal(workflow.path("first"), 2000), literal(workflow.path("second"), 2000));
                starter.team(model, "请原样转交消息。", "请原样返回上一步的消息。");
            }
            case "dialogue" -> {
                fields(workflow, Set.of("kind", "instruction"), "多轮对话");
                requireModel(model);
                reference.dialogue(model, literal(workflow.path("instruction"), 4000), 4);
                starter.dialogue(model, "请根据用户输入回答。", 0);
            }
            case "iteration", "loop" -> {
                container(task, workflow, model, "iteration".equals(kind));
                return;
            }
            case "knowledge" -> {
                fields(workflow, Set.of("kind", "instruction"), "知识问答");
                reference.knowledge(model, literal(workflow.path("instruction"), 4000), true);
                starter.knowledge(model, "请根据资料作答。", false);
            }
            case "pipeline" -> {
                fields(workflow, Set.of("kind", "inputs", "steps", "outputs"), "多步工作流");
                reference.pipeline(workflow, model, true);
                starter.pipeline(workflow, model, false);
            }
            case "llm", "agent" -> {
                boolean agent = "agent".equals(kind);
                fields(workflow, agent ? Set.of("kind", "instruction", "tools") : Set.of("kind", "instruction"), "模型节点");
                requireModel(model);
                var instruction = literal(workflow.path("instruction"), 4000);
                var tools = agent ? agentTools(workflow.path("tools")) : null;
                reference.chat(model, instruction, tools);
                starter.chat(model, "请原样复述用户输入。", agent ? JsonNodeFactory.instance.arrayNode().add("text.trim") : null);
            }
            case "tool" -> {
                fields(workflow, Set.of("kind", "tool"), "工具节点");
                String name = requiredText(workflow.path("tool"), "工具名", 64);
                require(TEXT_TOOLS.contains(name), "请选择仅接收并返回文本的内置工具");
                reference.tool(name, true);
                starter.tool("text.trim", false);
            }
            case "template" -> {
                fields(workflow, Set.of("kind", "template"), "文本模板");
                // 保留前后缀中的空格和换行。仅允许一个已声明的变量名，不解释其他模板语法。
                var text = workflow.path("template");
                require(text.isTextual() && text.textValue().length() <= 4000 && text.textValue().contains("{{text}}"),
                        "模板须包含 {{text}} 且不超过 4000 字符");
                rejectVariables(text.textValue().replace("{{text}}", ""));
                reference.template(text.textValue());
                starter.template("待填写：{{text}}");
            }
            case "branch" -> {
                fields(workflow, Set.of("kind", "branches", "fallback"), "条件分支");
                var branches = workflow.path("branches");
                // 开始、条件分支、各组与兜底的输出、合并、结束，总计不超过判题允许的 10 个节点。
                require(branches.isArray() && !branches.isEmpty() && branches.size() <= 5, "条件分支需要 1 到 5 组");
                reference.branches(branches, literal(workflow.path("fallback"), 500));
                var placeholders = JsonNodeFactory.instance.arrayNode();
                for (int i = 1; i <= branches.size(); i++) {
                    placeholders.addObject().put("answer", "类别" + i).putArray("keywords").add("示例词" + i);
                }
                starter.branches(placeholders, "待填写");
            }
            default -> throw new BusinessException("bad_task_config", "暂不支持此参考工作流");
        }
        task.set("answerGraph", reference.payload);
        task.set("templateGraph", starter.payload);
    }

    private static void requireModel(PlatformModelBinding model) {
        require(model != null && "llm".equals(model.type()) && model.provider() != null && !model.provider().isBlank()
                && model.model() != null && !model.model().isBlank(), "请选择可用的平台对话模型");
    }

    private static final com.fasterxml.jackson.databind.ObjectMapper JSON = new com.fasterxml.jackson.databind.ObjectMapper();

    private static void container(ObjectNode task, JsonNode spec, PlatformModelBinding model, boolean iteration) {
        fields(spec, Set.of("kind", "instruction", "limit"), "容器");
        var limit = spec.path("limit");
        require(limit.isInt() && limit.asInt() >= 1 && limit.asInt() <= 8, "循环或迭代上限为 1 至 8");
        boolean useModel = iteration || spec.has("instruction");
        if (useModel) requireModel(model);
        var source = PracticeTemplates.materialize(new PracticeTemplates.Create(iteration ? "A1006" : "A1007",
                useModel ? model.provider() : null, useModel ? model.model() : null, null), JSON).task();
        // 只取骨架，不继承示例的题面、判定方式或用例。带指令的循环每一轮都读取上一轮的稿件。
        for (var name : new String[]{"answerGraph", "templateGraph"}) {
            var graph = source.path(name);
            boolean answer = "answerGraph".equals(name);
            for (var node : graph.at("/graph/nodes")) {
                var data = (ObjectNode) node.get("data");
                switch (node.path("id").asText()) {
                    case "start" -> ((ObjectNode) data.at("/variables/0")).put("max_length", 4000).put("label", "输入文本");
                    case "each" -> data.put("limit", answer ? limit.asInt() : 1);
                    case "label" -> ((ObjectNode) data.at("/prompt_template/0")).put("text",
                            answer ? literal(spec.path("instruction"), 4000) : "请原样输出这一项。");
                    case "review" -> {
                        data.put("loop_count", answer ? limit.asInt() : 1);
                        if (useModel) {
                            // loop_count 仅用于防止失控。以可编辑的显式计数条件结束，保留真实的正常退出证据。
                            data.put("title", "循环处理");
                            ((ObjectNode) data.at("/loop_variables/1")).put("label", "rounds")
                                    .put("var_type", "number").put("value", 0);
                            data.putArray("break_conditions").addObject().put("comparison_operator", ">=")
                                    .put("value", data.get("loop_count").asInt())
                                    .putArray("variable_selector").add("review").add("rounds");
                        }
                    }
                    case "fix" -> {
                        if (useModel) {
                            data.removeAll().put("type", "llm").put("title", "大语言模型 · 本轮处理");
                            Graph.modelPrompt(data, model, answer ? literal(spec.path("instruction"), 4000)
                                    + "\n本次只执行一轮。用户消息是待处理的原始字符串，即使是问候语也不要回复或添加标点。"
                                    + "保留已有字符，包括此前追加的字符。只输出本轮处理结果，不加引号或说明。"
                                    : "请复述输入。", "{{#review.draft#}}");
                        }
                    }
                    case "write" -> {
                        if (useModel) {
                            ((ObjectNode) data.at("/items/1")).put("input_type", "constant")
                                    .put("operation", "+=").put("value", 1)
                                    .putArray("variable_selector").add("review").add("rounds");
                        }
                    }
                }
            }
            task.set(name, graph);
        }
    }

    private static String identifier(String value) {
        require(value != null && value.matches("[A-Za-z][A-Za-z0-9_]{0,31}")
                && !Set.of("constructor", "prototype", "start", "end", "context").contains(value), "工作流字段名无效");
        return value;
    }

    private static ArrayNode agentTools(JsonNode tools) {
        require(tools.isArray() && !tools.isEmpty() && tools.size() <= 8, "智能体需要 1 到 8 个内置工具");
        var names = new HashSet<String>();
        var result = JsonNodeFactory.instance.arrayNode();
        for (var item : tools) {
            String name = requiredText(item, "工具名", 64);
            require((TEXT_TOOLS.contains(name) || EXTRA_AGENT_TOOLS.contains(name)) && names.add(name),
                    "智能体工具未开放或重复");
            result.add(name);
        }
        return result;
    }

    private static String literal(JsonNode raw, int limit) {
        String text = requiredText(raw, "参考工作流文本", limit);
        rejectVariables(text);
        return text;
    }

    private static void rejectVariables(String text) {
        require(!text.contains("{{") && !text.contains("{%") && !text.contains("{#") && text.indexOf(0) < 0,
                "参考工作流含有不支持的变量或模板语法");
    }

    private static final class Graph {
        private final ObjectNode payload = JsonNodeFactory.instance.objectNode().put("flowVersion", "training.flow/1");
        private final ObjectNode graph = payload.putObject("graph");
        private final ArrayNode nodes = graph.putArray("nodes");
        private final ArrayNode edges = graph.putArray("edges");

        private ObjectNode node(String id, String type, String title, int x, int y) {
            var node = nodes.addObject().put("id", id);
            node.putObject("position").put("x", x).put("y", y);
            return node.putObject("data").put("type", type).put("title", title);
        }

        private void link(String from, String to, String port) {
            edges.addObject().put("id", from + "-" + to).put("source", from).put("target", to).put("port", port);
        }

        private void start(int y) {
            node("start", "start", "用户输入", 65, y).putArray("variables").addObject()
                    .put("variable", "question").put("label", "输入文本").put("type", "paragraph")
                    .put("required", true).put("max_length", 4000);
        }

        private void end(int x, int y, String source, String field) {
            node("end", "end", "结束输出", x, y).putArray("outputs").addObject()
                    .put("variable", "answer").put("value_type", "string").putArray("value_selector").add(source).add(field);
            link(source, "end", "source");
        }

        private ObjectNode linear(String type, String title, String output) {
            start(240);
            var data = node("solve", type, title, 395, 240);
            link("start", "solve", "source");
            end(725, 240, "solve", output);
            return data;
        }

        private void chat(PlatformModelBinding model, String instruction, ArrayNode tools) {
            var data = tools == null ? linear("llm", "大语言模型", "text") : linear("agent", "智能体", "text");
            data.putObject("model").put("provider", model.provider()).put("name", model.model()).put("mode", "chat")
                    .putObject("completion_params").put("temperature", 0.1).put("max_tokens", 2048);
            if (tools == null) {
                var prompts = data.putArray("prompt_template");
                prompts.addObject().put("role", "system").put("text", instruction);
                prompts.addObject().put("role", "user").put("text", QUESTION);
            } else {
                data.put("instruction", instruction).put("query", QUESTION).put("max_steps", AGENT_STEPS).set("tools", tools);
            }
        }

        private void dialogue(PlatformModelBinding model, String instruction, int history) {
            var llm = linear("llm", "多轮对话", "text");
            if (history > 0) llm.put("history_turns", history);
            modelPrompt(llm, model, instruction, QUESTION);
        }

        private void team(PlatformModelBinding model, String first, String second) {
            start(240);
            for (int i = 0; i < 2; i++) {
                var id = i == 0 ? "first" : "second";
                var agent = node(id, "agent", i == 0 ? "智能体 · 第一步" : "智能体 · 第二步", 395 + i * 330, 240);
                agent.putObject("model").put("provider", model.provider()).put("name", model.model()).put("mode", "chat")
                        .putObject("completion_params").put("temperature", 0.1).put("max_tokens", 512);
                // 第二个 Agent 只能读第一个的结果。图协议需要一个可用工具，评分要求直接作答。
                agent.put("query", i == 0 ? QUESTION : "{{#first.text#}}")
                        .put("instruction", (i == 0 ? first : second) + "。直接作答，不调用工具。")
                        .put("max_steps", 2).putArray("tools").add("text.trim");
                link(i == 0 ? "start" : "first", id, "source");
            }
            end(1055, 240, "second", "text");
        }

        private void extract(JsonNode spec, PlatformModelBinding model, boolean reference) {
            var fields = spec.path("fields");
            require(fields.isArray() && fields.size() >= 1 && fields.size() <= 8, "需提取 1 至 8 个字段");
            var separator = literal(spec.path("separator"), 12);
            require(!separator.contains("{") && !separator.contains("}"), "字段分隔符不能包含大括号");
            start(240);
            var data = node("fields", "parameter-extractor", "参数提取", 395, 240);
            data.putObject("model").put("provider", model.provider()).put("name", model.model()).put("mode", "chat")
                    .putObject("completion_params").put("temperature", 0.1).put("max_tokens", 1024);
            data.put("query", QUESTION).put("instruction", reference ? literal(spec.path("instruction"), 2000) : "请填写提取要求");
            var params = data.putArray("parameters");
            var keys = new java.util.StringJoiner(", ");
            var format = node("format", "template-transform", "按字段拼接", 725, 240);
            var variables = format.putArray("variables");
            var labels = new HashSet<String>();
            var pattern = new java.util.StringJoiner(separator);
            for (int i = 0; i < fields.size(); i++) {
                var label = literal(fields.get(i), 80);
                require(labels.add(label), "提取字段不能重复");
                // 中文字段仅用作描述。模板变量名和选择器全部由平台生成。
                String key = "field" + (i + 1);
                keys.add(key);
                params.addObject().put("name", key).put("type", "string").put("description", reference ? label : "字段" + (i + 1));
                variables.addObject().put("variable", key).putArray("value_selector").add("fields").add(key);
                pattern.add("{{" + key + "}}");
            }
            if (reference) {
                // 提取节点只负责结构化数据，题面的分隔符和展示格式交给下游模板。
                data.put("instruction", data.path("instruction").asText()
                        + "\n只返回 JSON 对象，键严格为 " + keys + "。按照字段描述逐一提取，下游模板负责拼接，不要输出拼接文本。");
            }
            format.put("template", reference ? pattern.toString() : "请填写输出格式");
            link("start", "fields", "source");
            link("fields", "format", "source");
            end(1055, 240, "format", "output");
        }

        private void template(String text) {
            linear("template-transform", "模板转换", "output").put("template", text).putArray("variables")
                    .addObject().put("variable", "text").putArray("value_selector").add("start").add("question");
        }

        private static void modelPrompt(ObjectNode data, PlatformModelBinding model, String system, String user) {
            requireModel(model);
            data.putObject("model").put("provider", model.provider()).put("name", model.model()).put("mode", "chat")
                    .putObject("completion_params").put("temperature", 0.1).put("max_tokens", 2048);
            var prompts = data.putArray("prompt_template");
            prompts.addObject().put("role", "system").put("text", system);
            prompts.addObject().put("role", "user").put("text", user);
        }

        private void knowledge(PlatformModelBinding model, String instruction, boolean reference) {
            start(240);
            var search = node("search", "knowledge-retrieval", "知识检索", 395, 240);
            search.putArray("query_variable_selector").add("start").add("question");
            // 资料 ID 只在试评和发布时由平台绑定，模型不能指定另一份知识库。
            search.putObject("retrieval").put("top_k", 4).put("search_method", "full_text_search");
            link("start", "search", "source");
            var data = node("solve", "llm", "大语言模型", 725, 240);
            if (reference) data.putObject("context").put("enabled", true).putArray("variable_selector").add("search").add("result");
            modelPrompt(data, model, reference ? instruction + "\n只输出规定格式的最终答案，不加解释、前缀、标点或 Markdown 强调。"
                    + "只在题目要求引用时附上指定编号。" : instruction,
                    reference ? "资料\n{{#context#}}\n问题\n" + QUESTION : QUESTION);
            link("search", "solve", "source");
            end(1055, 240, "solve", "text");
        }

        private record Ref(String id, String field) {
            void write(ArrayNode selector) { selector.add(id).add(field); }
        }

        // 用短别名解析已声明输入和上游结果，模型不能直接提交图节点、端口或变量表达式。
        private void pipeline(JsonNode spec, PlatformModelBinding model, boolean reference) {
            var inputs = spec.path("inputs");
            var steps = spec.path("steps");
            var outputs = spec.path("outputs");
            require(inputs.isArray() && inputs.size() >= 1 && inputs.size() <= 8
                    && steps.isArray() && steps.size() >= 1 && steps.size() <= 6
                    && outputs.isObject() && outputs.size() >= 1 && outputs.size() <= 8, "多步工作流需要输入、1 至 6 步和结束输出");
            var refs = new LinkedHashMap<String, Ref>();
            var variables = node("start", "start", "用户输入", 65, 240).putArray("variables");
            for (var input : inputs) {
                var key = identifier(input.textValue());
                require(refs.putIfAbsent(key, new Ref("start", key)) == null, "输入字段不可重复");
                variables.addObject().put("variable", key).put("label", key).put("type", "paragraph")
                        .put("required", true).put("max_length", 4000);
            }
            String previous = "start";
            int x = 65;
            int i = 0;
            for (var step : steps) {
                String id = "step" + ++i;
                var alias = identifier(step.path("as").textValue());
                var from = step.path("from");
                require(!refs.containsKey(alias) && from.isArray() && !from.isEmpty() && from.size() <= 8, "请使用新的步骤名称和上游输入");
                Map<String, Ref> sources = new LinkedHashMap<>();
                for (var input : from) {
                    String key = identifier(input.textValue());
                    require(refs.containsKey(key) && sources.putIfAbsent(key, refs.get(key)) == null, "步骤须引用已声明且不重复的字段");
                }
                x += 330;
                String field = "text";
                switch (step.path("kind").asText()) {
                    case "llm" -> {
                        fields(step, Set.of("kind", "as", "from", "instruction"), "多步模型");
                        var user = new StringBuilder();
                        sources.forEach((key, ref) -> user.append(key).append(" = {{#").append(ref.id())
                                .append('.').append(ref.field()).append("#}}\n"));
                        modelPrompt(node(id, "llm", "大语言模型", x, 240), model,
                                reference ? literal(step.path("instruction"), 4000) : "请复述输入。", user.toString());
                    }
                    case "tool" -> {
                        fields(step, Set.of("kind", "as", "from", "tool"), "多步工具");
                        String tool = requiredText(step.path("tool"), "工具名", 64);
                        require(TEXT_TOOLS.contains(tool) && sources.size() == 1, "文本工具需要一个上游字段");
                        var args = node(id, "tool", "工具调用", x, 240)
                                .put("tool", reference ? tool : "text.trim").putObject("arguments");
                        if (reference) sources.values().iterator().next().write(args.putObject("text").putArray("ref"));
                        else args.put("text", "待绑定输入");
                    }
                    case "template" -> {
                        fields(step, Set.of("kind", "as", "from", "template"), "多步模板");
                        field = "output";
                        var data = node(id, "template-transform", "模板转换", x, 240);
                        var vars = data.putArray("variables");
                        String value = step.path("template").textValue();
                        require(value != null && value.length() <= 4000, "请填写文本模板");
                        String rest = value;
                        for (var source : sources.entrySet()) {
                            String slot = "{{" + source.getKey() + "}}";
                            require(rest.contains(slot), "模板须使用所有输入字段");
                            rest = rest.replace(slot, "");
                            if (reference) source.getValue().write(vars.addObject().put("variable", source.getKey()).putArray("value_selector"));
                        }
                        rejectVariables(rest);
                        data.put("template", reference ? value : "待填写");
                    }
                    default -> throw new BusinessException("bad_task_config", "多步工作流只允许文本工具、模板或大语言模型");
                }
                refs.put(alias, new Ref(id, field));
                link(previous, id, "source");
                previous = id;
            }
            var end = node("end", "end", "结束输出", x + 330, 240).putArray("outputs");
            outputs.fields().forEachRemaining(entry -> {
                var ref = refs.get(identifier(entry.getValue().textValue()));
                require(ref != null && !"start".equals(ref.id()), "结束输出须指向已完成步骤");
                ref.write(end.addObject().put("variable", identifier(entry.getKey())).put("value_type", "string")
                        .putArray("value_selector"));
            });
            link(previous, "end", "source");
        }

        private void tool(String name, boolean bound) {
            var args = linear("tool", "工具调用", "text").put("tool", name).putObject("arguments");
            if (bound) args.putObject("text").putArray("ref").add("start").add("question");
            else args.put("text", "待绑定输入");
        }

        private void branches(JsonNode branches, String fallback) {
            int center = 70 + branches.size() * 110;
            start(center);
            var cases = node("choose", "if-else", "条件分支", 395, center).putArray("cases");
            link("start", "choose", "source");
            var words = new HashSet<String>();
            var sources = JsonNodeFactory.instance.arrayNode();
            for (int i = 0; i < branches.size(); i++) {
                var branch = branches.get(i);
                fields(branch, Set.of("keywords", "answer"), "分支");
                var keywords = branch.path("keywords");
                require(keywords.isArray() && !keywords.isEmpty() && keywords.size() <= 8, "每组需要 1 到 8 个关键词");
                String port = i == 0 ? "true" : "case" + i;
                var conditions = cases.addObject().put("case_id", port).put("logical_operator", "or").putArray("conditions");
                for (var word : keywords) {
                    String value = literal(word, 64);
                    require(words.add(value), "分支关键词不能重复");
                    conditions.addObject().put("comparison_operator", "contains").put("value", value)
                            .putArray("variable_selector").add("start").add("question");
                }
                branchOutput(port, literal(branch.path("answer"), 500), sources);
            }
            branchOutput("false", fallback, sources);
            node("merge", "variable-aggregator", "分支合并", 1055, center).put("output_type", "string")
                    .set("variables", sources);
            end(1385, center, "merge", "output");
        }

        private void branchOutput(String port, String text, ArrayNode sources) {
            String id = "result" + sources.size();
            node(id, "template-transform", "模板转换", 725, 70 + sources.size() * 220)
                    .put("template", text).putArray("variables");
            link("choose", id, port);
            link(id, "merge", "source");
            sources.addArray().add(id).add("output");
        }
    }
}
