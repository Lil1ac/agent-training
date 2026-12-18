package com.agent.training.common.workflow.plan;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;

import static com.agent.training.common.workflow.plan.WorkflowCompiler.require;
import static com.agent.training.common.workflow.plan.WorkflowPlan.*;

/** 逐节点建立符号表。控制边决定可见范围，非相邻变量引用额外生成数据依赖。 */
final class NodeBindings {
    private static final Pattern FIELD = Pattern.compile("[A-Za-z_][A-Za-z0-9_-]{0,63}");
    private static final Pattern SLOT = Pattern.compile("\\{\\{\\s*([A-Za-z_][A-Za-z0-9_-]*)\\s*}}");
    private static final Pattern PROMPT = Pattern.compile("\\{\\{#([^{}]+)#}}");
    private final Set<String> ancestors;
    private final Map<String, Map<String, Kind>> schema;
    private final Set<String> dependencies;
    private final Set<String> reads = new LinkedHashSet<>();
    private final Map<String, Kind> outputs = new HashMap<>();

    NodeBindings(Set<String> ancestors, Map<String, Map<String, Kind>> schema, Set<String> direct) {
        this.ancestors = ancestors;
        this.schema = schema;
        dependencies = new LinkedHashSet<>(direct);
    }

    Set<String> reads() { return Set.copyOf(reads); }
    List<String> dependencies() { return List.copyOf(dependencies); }
    Map<String, Kind> outputs() { return Map.copyOf(outputs); }

    void declare(String field, Kind kind) {
        require(outputs.putIfAbsent(field, kind) == null, "节点输出字段重名");
    }

    void capture(String id) {
        require(ancestors.contains(id), "子图引用了不可用的外部节点");
        dependencies.add(id);
        reads.add(id);
    }

    Operation compile(String type, JsonNode data) {
        return switch (type) {
            case "start" -> start(data);
            case "template-transform" -> template(data);
            case "knowledge-retrieval" -> retrieval(data);
            case "llm" -> chat(data);
            case "http-request" -> http(data);
            case "agent" -> agent(data);
            case "list-operator" -> ListSelection.compile(data, this);
            case "question-classifier", "parameter-extractor" ->
                    StructuredModel.compile(type.equals("question-classifier"), data, this);
            case "tool" -> ToolCatalog.bind(data, this);
            case "if-else" -> Conditions.choice(data, this::selector);
            case "variable-aggregator" -> merge(data);
            case "code" -> "training.expr/1".equals(data.path("language").asText())
                    ? NumericExpression.compile(data, this) : SandboxCode.compile(data, this);
            case "document-extractor" -> document(data);
            case "answer" -> new Answer(inline(data.path("answer")));
            case "end" -> end(data);
            default -> throw new IllegalArgumentException("不支持的节点类型");
        };
    }

    private Document document(JsonNode data) {
        var dataset = resourceId(data.path("dataset_id"));
        var document = resourceId(data.path("document_id"));
        declare("text", Kind.TEXT);
        return new Document(dataset, document);
    }

    private static UUID resourceId(JsonNode value) {
        String source = text(value, 36, false);
        UUID id = UUID.fromString(source);
        require(id.toString().equalsIgnoreCase(source), "请选择有效的知识库和文档");
        return id;
    }

    private Http http(JsonNode data) {
        String endpoint = fieldName(data.path("endpoint"));
        var values = data.path("arguments");
        require(values.isObject() && values.size() <= 12, "请检查 HTTP 参数");
        var args = new LinkedHashMap<String, Value>();
        values.fields().forEachRemaining(item -> {
            String key = item.getKey();
            require(FIELD.matcher(key).matches(), "HTTP 参数名称无效");
            var raw = item.getValue();
            if (raw.isObject()) {
                require(raw.size() == 1 && raw.has("ref"), "HTTP 引用需明确指出字段");
                var source = selector(raw.get("ref"));
                require(Set.of(Kind.TEXT, Kind.NUMBER, Kind.BOOLEAN).contains(source.kind()), "HTTP 参数仅支持标量");
                args.put(key, new Value(source, null));
            } else {
                require(raw.isTextual() || raw.isBoolean() || raw.isNumber(), "HTTP 参数仅支持标量");
                args.put(key, new Value(null, Conditions.literal(raw.isTextual() ? Kind.TEXT
                        : raw.isBoolean() ? Kind.BOOLEAN : Kind.NUMBER, raw)));
            }
        });
        declare("body", Kind.TEXT);
        declare("status_code", Kind.NUMBER);
        return new Http(endpoint, Map.copyOf(args));
    }

    private Agent agent(JsonNode data) {
        var tools = new LinkedHashSet<String>();
        for (var item : list(data, "tools", 8, false)) {
            String name = text(item, 64, false);
            if (!ToolCatalog.external(name)) ToolCatalog.signature(name);
            require(tools.add(name), "Agent 工具重复");
        }
        int limit = ContainerPlan.bounded(data, "max_steps", 4, 6);
        var settings = com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.objectNode();
        settings.set("model", data.path("model"));
        if (data.has("history_turns")) settings.set("history_turns", data.get("history_turns"));
        var prompts = settings.putArray("prompt_template");
        prompts.addObject().put("role", "system").put("text", text(data.path("instruction"), 4000, false));
        prompts.addObject().put("role", "user").put("text", text(data.path("query"), 8000, false));
        var model = chat(settings);
        declare("steps", Kind.NUMBER);
        declare("tool_calls", Kind.NUMBER);
        declare("observation_reads", Kind.NUMBER);
        int bytes = ContainerPlan.bounded(data, "context_bytes", 32768, 64000);
        require(bytes >= 4096, "Agent 上下文至少需要 4096 字节");
        return new Agent(model, List.copyOf(tools), limit, bytes);
    }

    private Merge merge(JsonNode data) {
        var choices = new ArrayList<Reference>();
        for (var raw : list(data, "variables", 16, false)) {
            var source = selector(raw);
            require(!choices.contains(source) && (choices.isEmpty() || source.kind() == choices.get(0).kind()),
                    "聚合字段必须互不重复且类型相同");
            choices.add(source);
        }
        var type = choices.get(0).kind();
        require(type.wire().equalsIgnoreCase(data.path("output_type").asText(type.wire())), "聚合字段与输出类型不匹配");
        outputs.put("output", type);
        return new Merge(List.copyOf(choices));
    }

    private Start start(JsonNode data) {
        var fields = new ArrayList<Input>();
        for (var raw : list(data, "variables", 16, true)) {
            String name = field(raw);
            String type = raw.path("type").asText();
            var kind = switch (type) {
                case "text-input", "paragraph", "select", "file" -> Kind.TEXT;
                case "number" -> Kind.NUMBER;
                case "checkbox" -> Kind.BOOLEAN;
                default -> throw new IllegalArgumentException("开始节点只支持文本、数字、下拉、复选框和单文件");
            };
            require(outputs.putIfAbsent(name, kind) == null, "开始节点变量重名");
            var options = new ArrayList<String>();
            if (type.equals("select")) {
                for (var option : list(raw, "options", 128, false)) options.add(text(option, 256, false));
            }
            int limit = raw.path("max_length").asInt(12000);
            require(limit >= 0, "开始节点输入长度无效");
            var fallback = raw.get("default");
            require(fallback == null || fallback.isValueNode(), "开始节点默认值类型无效");
            boolean attachment = type.equals("file");
            if (attachment) {
                require(fields.stream().noneMatch(Input::attachment), "每个工作流仅支持一个文件输入");
                require(fallback == null || fallback.isNull() || fallback.isTextual() && fallback.asText().isBlank(),
                        "附件不允许默认值");
                // 附件正文有独立的解析上限，不使用文本框长度。
                limit = 12000;
            }
            var input = new Input(name, kind, raw.path("required").asBoolean(),
                    limit == 0 ? 12000 : Math.min(limit, 12000), List.copyOf(options), fallback, attachment);
            if (fallback != null && !fallback.asText("").isBlank()) input.bind(fallback);
            fields.add(input);
        }
        return new Start(List.copyOf(fields));
    }

    private Template template(JsonNode data) {
        Map<String, Reference> variables = new HashMap<>();
        for (var variable : list(data, "variables", 24, true)) {
            String name = field(variable);
            var ref = selector(variable.path("value_selector"));
            require(variables.putIfAbsent(name, ref) == null, "模板变量重名");
        }
        outputs.put("output", Kind.TEXT);
        return new Template(expression(text(data.path("template"), 12000, true), SLOT, variables::get));
    }

    private Retrieval retrieval(JsonNode data) {
        var dataset = resourceId(data.path("dataset_id"));
        var query = selector(data.path("query_variable_selector"));
        require(query.kind() == Kind.TEXT, "检索查询必须是文本");
        var config = data.path("retrieval");
        require(config.isObject(), "请配置检索参数");
        var allowed = Set.of("top_k", "search_method", "reranking_enable", "reranking_model");
        config.fieldNames().forEachRemaining(field -> require(allowed.contains(field), "不支持的检索参数：" + field));
        require(!config.hasNonNull("reranking_enable") || config.path("reranking_enable").isBoolean(),
                "重排开关必须为布尔值");
        UUID reranker = null;
        if (config.path("reranking_enable").asBoolean()) {
            String id = config.at("/reranking_model/id").asText("");
            require(id.length() == 36, "请选择平台重排模型");
            reranker = UUID.fromString(id);
            require(reranker.toString().equalsIgnoreCase(id), "重排模型编号无效");
        }
        var top = config.path("top_k");
        require(top.isIntegralNumber() && top.canConvertToInt() && top.asInt() >= 1 && top.asInt() <= 10,
                "知识检索 Top K 必须在 1 到 10 之间");
        String method = switch (config.path("search_method").asText("semantic_search")) {
            case "full_text_search" -> "FULL_TEXT";
            case "semantic_search" -> "SEMANTIC";
            case "hybrid_search" -> "HYBRID";
            default -> throw new IllegalArgumentException("暂不支持该检索方式");
        };
        outputs.put("result", Kind.PASSAGES);
        return new Retrieval(dataset, query, top.asInt(), method, reranker);
    }

    private Chat chat(JsonNode data) {
        var model = data.path("model");
        var context = data.path("context");
        Reference source = context.path("enabled").asBoolean() ? selector(context.path("variable_selector")) : null;
        require(source == null || source.kind() == Kind.PASSAGES, "大模型上下文必须引用检索结果");
        var prompts = new ArrayList<Prompt>();
        int total = 0;
        boolean used = false;
        boolean meaningful = false;
        for (var raw : list(data, "prompt_template", 8, false)) {
            String role = raw.path("role").asText();
            require(Set.of("user", "system", "assistant").contains(role), "不支持该提示词角色");
            raw.fieldNames().forEachRemaining(key -> require(Set.of("role", "text", "id").contains(key),
                    "提示词仅允许角色、正文和消息编号"));
            String text = text(raw.path("text"), 8000, true);
            total += text.length();
            meaningful |= !text.isBlank();
            used |= text.contains("{{#context#}}");
            var body = expression(text, PROMPT, token -> {
                if (token.equals("context")) return source;
                var pair = token.split("\\.", -1);
                require(pair.length == 2, "提示词需要引用上游节点的已声明字段");
                return resolve(pair[0], pair[1]);
            });
            prompts.add(new Prompt(role, body));
        }
        require(meaningful && total <= 16000, "请填写提示词，总长度上限 16000 字符");
        require(source == null || used, "开启上下文后需在提示词中使用 {{#context#}}");
        outputs.put("text", Kind.TEXT);
        var window = data.path("history_turns");
        require(window.isMissingNode() || window.isIntegralNumber() && window.canConvertToInt()
                && window.intValue() >= 0 && window.intValue() <= WorkflowPlan.MAX_HISTORY_TURNS,
                "历史对话轮数应为 0 到 " + WorkflowPlan.MAX_HISTORY_TURNS + " 的整数");
        return model(model, prompts, window.asInt(WorkflowPlan.MAX_HISTORY_TURNS));
    }

    Chat model(JsonNode model, List<Prompt> prompts) {
        // 分类和提取使用明确绑定的文本，不能隐式注入上轮问题。
        return model(model, prompts, 0);
    }

    private Chat model(JsonNode model, List<Prompt> prompts, int historyTurns) {
        require("chat".equals(model.path("mode").asText()), "请选择对话模型");
        return new Chat(text(model.path("provider"), 255, false), text(model.path("name"), 255, false),
                parameters(model.path("completion_params")), List.copyOf(prompts), historyTurns);
    }

    Expression inline(JsonNode value) {
        return expression(text(value, 8000, false), PROMPT, token -> {
            var pair = token.split("\\.", -1);
            require(pair.length == 2, "请引用上游节点的已声明字段");
            return resolve(pair[0], pair[1]);
        });
    }

    static Map<String, Number> parameters(JsonNode params) {
        var accepted = new LinkedHashMap<String, Number>();
        require(params.isMissingNode() || params.isObject(), "模型参数格式无效");
        params.fields().forEachRemaining(entry -> {
            var value = entry.getValue();
            double n = value.asDouble();
            boolean valid = value.isNumber() && Double.isFinite(n) && switch (entry.getKey()) {
                case "temperature" -> n >= 0 && n <= 2;
                case "top_p" -> n >= 0 && n <= 1;
                case "max_tokens" -> value.isIntegralNumber() && n >= 1 && n <= 4096;
                case "top_k" -> value.isIntegralNumber() && n >= 1 && n <= 200;
                case "seed" -> value.isIntegralNumber() && value.canConvertToInt();
                case "presence_penalty", "frequency_penalty" -> n >= -2 && n <= 2;
                case "repetition_penalty" -> n > 0 && n <= 2;
                default -> false;
            };
            require(valid, "存在不支持或超出范围的模型参数");
            accepted.put(entry.getKey(), value.numberValue());
        });
        accepted.putIfAbsent("max_tokens", 2048);
        return java.util.Collections.unmodifiableMap(accepted);
    }

    private End end(JsonNode data) {
        var fields = new LinkedHashMap<String, Reference>();
        for (var raw : list(data, "outputs", 16, false)) {
            var ref = selector(raw.path("value_selector"));
            String name = field(raw);
            String expected = ref.kind().wire();
            require(expected.equalsIgnoreCase(raw.path("value_type").asText(expected)), "结束节点输出类型与引用不一致");
            require(fields.putIfAbsent(name, ref) == null, "结束节点输出重名");
            outputs.put(name, ref.kind());
        }
        return new End(java.util.Collections.unmodifiableMap(fields));
    }

    Reference selector(JsonNode selector) {
        require(selector.isArray() && selector.size() == 2 && selector.get(0).isTextual() && selector.get(1).isTextual(),
                "请选择上游节点和字段");
        return resolve(selector.get(0).textValue(), selector.get(1).textValue());
    }

    Reference resolve(String id, String field) {
        require(ancestors.contains(id) && schema.get(id).containsKey(field), "只能引用存在且已连通的上游字段");
        dependencies.add(id);
        reads.add(id);
        return new Reference(id, field, schema.get(id).get(field));
    }

    private static Expression expression(String text, Pattern token, Function<String, Reference> lookup) {
        var parts = new ArrayList<Part>();
        var matcher = token.matcher(text);
        int offset = 0;
        while (matcher.find()) {
            literal(parts, text.substring(offset, matcher.start()));
            var reference = lookup.apply(matcher.group(1));
            require(reference != null && parts.size() < 256, "模板变量未声明或引用过多");
            parts.add(new Part(null, reference));
            offset = matcher.end();
        }
        literal(parts, text.substring(offset));
        return new Expression(List.copyOf(parts));
    }

    private static void literal(List<Part> parts, String value) {
        require(!value.contains("{{") && !value.contains("{%") && !value.contains("{#"), "模板只支持简单变量替换");
        if (!value.isEmpty()) parts.add(new Part(value, null));
    }

    private static String field(JsonNode node) {
        return fieldName(node.path("variable"));
    }

    static String fieldName(JsonNode value) {
        String name = text(value, 64, false);
        require(FIELD.matcher(name).matches() && !Set.of("__proto__", "prototype", "constructor").contains(name),
                "变量名称格式无效");
        return name;
    }

    static JsonNode list(JsonNode data, String field, int max, boolean empty) {
        JsonNode value = data.path(field);
        require(value.isArray() && value.size() <= max && (empty || !value.isEmpty()), "请检查节点字段 " + field);
        return value;
    }

    static String text(JsonNode value, int limit, boolean blank) {
        require(value.isTextual() && value.textValue().length() <= limit && (blank || !value.asText().isBlank()),
                "节点配置为空、过长或类型错误");
        return value.textValue();
    }
}
