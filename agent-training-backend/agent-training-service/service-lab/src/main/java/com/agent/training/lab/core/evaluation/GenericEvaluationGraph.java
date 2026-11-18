package com.agent.training.lab.core.evaluation;

import com.agent.training.lab.common.step.GraphDataHelper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/** 将已提交图投影为受控的普通工作流。环境、外部工具及未明确支持的节点不会进入回放。 */
final class GenericEvaluationGraph {
    private static final int MAX_NODES = 10;
    private static final Set<String> TYPES = Set.of("start", "template-transform", "llm", "knowledge-retrieval", "end");
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9_-]{1,128}");
    private static final Pattern FIELD = Pattern.compile("[A-Za-z_][A-Za-z0-9_-]{0,63}");
    private static final Pattern REFERENCE = Pattern.compile("\\{\\{#([^{}]*?)#}}");
    private static final Pattern INTERPOLATION = Pattern.compile("\\{\\{\\s*([A-Za-z_][A-Za-z0-9_]*)\\s*}}");
    private static final Set<String> VALUE_TYPES = Set.of("string", "number", "boolean", "object", "array",
            "array[string]", "array[number]", "array[object]", "array[boolean]");

    record Prepared(Map<String, Object> graph, Set<String> retrievalIds, Set<String> availableOutputs) {}

    private record Node(String id, String type, JsonNode data) {}

    private final ObjectMapper mapper;
    private final UUID corpus;
    private final Map<String, Set<String>> available = new LinkedHashMap<>();
    private final Set<String> retrievals = new HashSet<>();

    private GenericEvaluationGraph(ObjectMapper mapper, UUID corpus) {
        this.mapper = mapper;
        this.corpus = corpus;
    }

    static Prepared prepare(Map<String, Object> graph, UUID corpus, Map<String, String> inputs, ObjectMapper mapper) {
        return new GenericEvaluationGraph(mapper, corpus).project(graph, inputs);
    }

    private Prepared project(Map<String, Object> graph, Map<String, String> inputs) {
        var nodes = GraphDataHelper.getNodes(graph);
        var edges = GraphDataHelper.getEdges(graph);
        require(nodes.size() >= 2 && nodes.size() <= MAX_NODES && edges.size() == nodes.size() - 1);
        Map<String, Node> byId = new LinkedHashMap<>();
        String start = null;
        String end = null;
        for (var node : nodes) {
            var id = GraphDataHelper.getNodeId(node);
            var type = GraphDataHelper.getNodeType(node);
            require(node.get("id") instanceof String && id != null && ID.matcher(id).matches()
                    && type != null && TYPES.contains(type)
                    && byId.putIfAbsent(id, new Node(id, type, mapper.valueToTree(GraphDataHelper.getNodeData(node)))) == null);
            if ("start".equals(type)) {
                require(start == null);
                start = id;
            } else if ("end".equals(type)) {
                require(end == null);
                end = id;
            }
        }
        require(start != null && end != null);

        Map<String, String> next = new LinkedHashMap<>();
        for (var edge : edges) {
            require(edge.get("source") instanceof String && edge.get("target") instanceof String);
            String source = (String) edge.get("source");
            String target = (String) edge.get("target");
            require(byId.containsKey(source) && byId.containsKey(target) && next.putIfAbsent(source, target) == null);
        }

        var projectedNodes = new ArrayList<Map<String, Object>>();
        var projectedEdges = new ArrayList<Map<String, Object>>();
        var visited = new HashSet<String>();
        var outputs = Set.<String>of();
        for (String id = start; id != null; id = next.get(id)) {
            require(visited.add(id));
            Node source = byId.get(id);
            ObjectNode data = switch (source.type()) {
                case "start" -> startData(source, inputs);
                case "template-transform" -> template(source);
                case "llm" -> llm(source);
                case "knowledge-retrieval" -> retrieval(source);
                default -> endData(source);
            };
            if ("end".equals(source.type())) {
                require(next.get(id) == null);
                outputs = Set.copyOf(available.get(id));
            }
            projectedNodes.add(KnowledgeQaGraph.node(mapper, id, source.type(), source.type(), data));
            String target = next.get(id);
            if (target != null) projectedEdges.add(KnowledgeQaGraph.edge(id, target, source.type(), byId.get(target).type()));
        }
        require(visited.size() == byId.size() && visited.contains(end));
        return new Prepared(Map.of("nodes", projectedNodes, "edges", projectedEdges), Set.copyOf(retrievals), outputs);
    }

    private ObjectNode startData(Node node, Map<String, String> inputs) {
        var data = mapper.createObjectNode();
        var variables = data.putArray("variables");
        var names = new HashSet<String>();
        for (JsonNode variable : list(node.data().path("variables"), 16, true)) {
            String name = field(variable.path("variable"));
            String type = variable.path("type").asText();
            int limit = variable.path("max_length").asInt(8000);
            require(names.add(name) && Set.of("text-input", "paragraph").contains(type) && limit >= 0);
            // 使用当前提交所声明的长度、必填和默认值。引擎用同样的输入约束运行正式用例。
            String test = inputs.get(name);
            require(test == null || limit == 0 || test.codePointCount(0, test.length()) <= limit);
            boolean required = variable.path("required").asBoolean(false);
            require(!required || test != null && !test.isBlank() || variable.path("default").isTextual()
                    && !variable.path("default").textValue().isBlank());
            var output = variables.addObject().put("variable", name).put("label", name).put("type", type)
                    .put("required", required).put("max_length", limit);
            if (variable.path("default").isTextual()) output.put("default", text(variable.path("default"), 12000, true));
        }
        require(names.containsAll(inputs.keySet()));
        available.put(node.id(), names);
        return data;
    }

    private ObjectNode template(Node node) {
        String template = text(node.data().path("template"), 12000, true);
        var data = mapper.createObjectNode().put("template", template);
        var variables = data.putArray("variables");
        var names = new HashSet<String>();
        for (JsonNode binding : list(node.data().path("variables"), 24, true)) {
            String variable = field(binding.path("variable"));
            require(names.add(variable));
            variables.addObject().put("variable", variable).set("value_selector", selector(binding.path("value_selector")));
        }
        var matcher = INTERPOLATION.matcher(template);
        while (matcher.find()) require(names.contains(matcher.group(1)));
        String literal = matcher.replaceAll("");
        require(List.of("{{", "{%", "{#").stream().noneMatch(literal::contains));
        available.put(node.id(), Set.of("output"));
        return data;
    }

    private ObjectNode retrieval(Node node) {
        require(corpus != null);
        JsonNode query = selector(node.data().path("query_variable_selector"));
        ObjectNode result = KnowledgeQaGraph.retrievalData(mapper, node.data(), corpus, query);
        available.put(node.id(), Set.of("result"));
        retrievals.add(node.id());
        return result;
    }

    private ObjectNode llm(Node node) {
        JsonNode raw = node.data();
        JsonNode model = raw.path("model");
        require("chat".equals(model.path("mode").asText())
                && !raw.path("structured_output_enabled").asBoolean(false)
                && !raw.path("vision").path("enabled").asBoolean(false));
        ObjectNode data = mapper.createObjectNode();
        ObjectNode params = data.putObject("model").put("provider", text(model.path("provider"), 255, false))
                .put("name", text(model.path("name"), 255, false)).put("mode", "chat").putObject("completion_params");
        model.path("completion_params").fields().forEachRemaining(entry -> {
            if (KnowledgeQaGraph.MODEL_PARAMS.contains(entry.getKey()) && entry.getValue().isNumber()) {
                params.set(entry.getKey(), entry.getValue());
            }
        });
        require(!params.has("max_tokens") || params.path("max_tokens").isIntegralNumber()
                && params.path("max_tokens").asInt() >= 1 && params.path("max_tokens").asInt() <= 4096);
        params.putIfAbsent("max_tokens", mapper.getNodeFactory().numberNode(2048));
        JsonNode context = raw.path("context");
        boolean usesContext = context.path("enabled").asBoolean(false);
        var projectedContext = data.putObject("context").put("enabled", usesContext);
        if (usesContext) {
            JsonNode reference = selector(context.path("variable_selector"));
            require(retrievals.contains(reference.get(0).asText()) && "result".equals(reference.get(1).asText()));
            projectedContext.set("variable_selector", reference);
        }
        var prompts = data.putArray("prompt_template");
        int total = 0;
        for (JsonNode prompt : list(raw.path("prompt_template"), 8, false)) {
            String role = prompt.path("role").asText();
            require(Set.of("system", "user", "assistant").contains(role) && !prompt.path("jinja2_text").isTextual());
            String source = text(prompt.path("text"), 8000, true);
            total += source.length();
            validatePrompt(source, usesContext);
            prompts.addObject().put("role", role).put("text", source);
        }
        require(total <= 16000);
        if (Set.of("tagged", "separated").contains(raw.path("reasoning_format").asText())) {
            data.set("reasoning_format", raw.path("reasoning_format"));
        }
        available.put(node.id(), Set.of("text"));
        return data;
    }

    private void validatePrompt(String source, boolean usesContext) {
        var matcher = REFERENCE.matcher(source);
        while (matcher.find()) {
            String reference = matcher.group(1);
            if (usesContext && "context".equals(reference)) continue;
            var parts = reference.split("\\.", -1);
            require(parts.length == 2 && available.getOrDefault(parts[0], Set.of()).contains(parts[1]));
        }
        require(!matcher.replaceAll("").contains("{{#"));
    }

    private ObjectNode endData(Node node) {
        var data = mapper.createObjectNode();
        var outputs = data.putArray("outputs");
        var names = new HashSet<String>();
        for (JsonNode output : list(node.data().path("outputs"), 16, false)) {
            String name = field(output.path("variable"));
            require(names.add(name));
            String type = output.path("value_type").asText("string");
            require(VALUE_TYPES.contains(type));
            outputs.addObject().put("variable", name).put("value_type", type)
                    .set("value_selector", selector(output.path("value_selector")));
        }
        available.put(node.id(), names);
        return data;
    }

    private JsonNode selector(JsonNode value) {
        require(value.isArray() && value.size() == 2 && value.get(0).isTextual() && value.get(1).isTextual()
                && available.getOrDefault(value.get(0).asText(), Set.of()).contains(value.get(1).asText()));
        return value;
    }

    private static JsonNode list(JsonNode value, int limit, boolean empty) {
        require(value.isArray() && (empty || !value.isEmpty()) && value.size() <= limit);
        return value;
    }

    private static String field(JsonNode node) {
        String name = text(node, 64, false);
        require(FIELD.matcher(name).matches());
        return name;
    }

    private static String text(JsonNode node, int max, boolean blank) {
        require(node.isTextual() && node.textValue().length() <= max && (blank || !node.textValue().isBlank()));
        return node.textValue();
    }

    private static void require(boolean condition) {
        if (!condition) throw new IllegalArgumentException("自动判题要求可回放的开始、模板转换、大模型、知识检索及结束节点单链，请检查变量和连接");
    }
}
