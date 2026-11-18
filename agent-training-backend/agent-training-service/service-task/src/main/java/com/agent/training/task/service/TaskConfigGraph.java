package com.agent.training.task.service;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import static com.agent.training.task.service.TaskConfigImportService.fields;
import static com.agent.training.task.service.TaskConfigImportService.require;
import static com.agent.training.task.service.TaskConfigImportService.requiredText;

/** v1 的模板允许缺少待练习节点和连线，参考图必须给出一条完整链路。 */
record TaskConfigGraph(String start, Map<String, JsonNode> nodes, Set<Link> links, Map<String, JsonNode> inputs,
                       Set<String> environment, Map<String, Integer> order, String label) {
    private static final Set<String> GRAPH_FIELDS = Set.of("graph", "features", "environment_variables",
            "conversation_variables");
    private static final Set<String> NODE_TYPES = Set.of("start", "template-transform", "knowledge-retrieval", "llm", "end");
    private static final Set<String> SELECTOR_KEYS = Set.of("value_selector", "variable_selector", "query_variable_selector");
    private static final Set<String> CREDENTIAL_KEYS = Set.of("apikey", "authorization", "accesstoken", "refreshtoken",
            "password", "secret", "clientsecret", "privatekey", "token", "credentials", "accesskey", "secretkey");
    private static final Set<String> RESERVED_KEYS = Set.of("__proto__", "prototype", "constructor");
    private static final Set<String> SYSTEM_VARIABLES = Set.of("files", "user_id", "app_id", "workflow_id", "workflow_run_id");
    private static final Pattern INLINE_SELECTOR = Pattern.compile("\\{\\{#([^#{}]+)#}}");
    private static final Pattern CREDENTIAL_LITERAL = Pattern.compile(
            "(?i)-----BEGIN [A-Z ]*PRIVATE KEY-----|\\bBearer\\s+[-A-Za-z0-9._~+/=]{12,}|"
                    + "\\b(?:sk-(?:proj-)?[A-Za-z0-9_-]{20,}|ghp_[A-Za-z0-9]{20,})\\b");

    static TaskConfigGraph read(JsonNode payload, boolean answer, Set<String> warnings) {
        String label = answer ? "参考答案图" : "学生模板图";
        fields(payload, GRAPH_FIELDS, label);
        if (payload.has("features")) require(payload.path("features").isObject(), label + "的 features 须为对象");
        Set<String> environment = variableNames(payload.path("environment_variables"), label, "环境变量");
        variableNames(payload.path("conversation_variables"), label, "会话变量");
        if (!environment.isEmpty()) warnings.add("任务包含环境变量，学生可读取模板中的变量值。");
        JsonNode graph = payload.path("graph");
        JsonNode rawNodes = graph.path("nodes");
        JsonNode rawEdges = graph.path("edges");
        require(rawNodes.isArray() && !rawNodes.isEmpty() && rawNodes.size() <= 100, label + "须有 1 到 100 个节点");
        require(rawEdges.isArray() && rawEdges.size() <= 99, label + "的连线须为数组，最多 99 条");
        Map<String, JsonNode> nodes = new LinkedHashMap<>();
        Map<String, String> next = new LinkedHashMap<>();
        Set<String> previous = new HashSet<>();
        Set<String> edgeIds = new HashSet<>();
        Set<Link> links = new LinkedHashSet<>();
        String start = null;
        int endCount = 0;
        for (JsonNode node : rawNodes) {
            String id = id(node.path("id"), label + "节点 ID");
            require(nodes.putIfAbsent(id, node) == null, label + "节点 ID 重复：" + id);
            String type = type(node);
            require(NODE_TYPES.contains(type), label + "的节点 " + id + " 类型不受支持：" + type);
            if ("start".equals(type)) {
                require(start == null, label + "只能有一个开始节点");
                start = id;
            }
            if ("end".equals(type)) endCount++;
            if ("llm".equals(type)) {
                JsonNode model = node.path("data").path("model");
                String provider = model.path("provider").asText("").strip();
                String name = model.path("name").asText("").strip();
                warnings.add(provider.isEmpty() || name.isEmpty()
                        ? "LLM 节点 " + id + " 尚未配置模型，请在试运行前选择平台模型。"
                        : "LLM 节点 " + id + " 依赖模型 " + provider + " / " + name + "，请确认学生可用后试运行。");
            }
        }
        require(start != null, label + "缺少开始节点");
        require(answer ? endCount == 1 : endCount <= 1, label + "的结束节点数量不正确");
        for (JsonNode edge : rawEdges) {
            String edgeId = id(edge.path("id"), label + "连线 ID");
            String source = id(edge.path("source"), label + "连线起点");
            String target = id(edge.path("target"), label + "连线终点");
            require(edgeIds.add(edgeId), label + "连线 ID 重复：" + edgeId);
            require(nodes.containsKey(source) && nodes.containsKey(target), label + "连线引用了不存在的节点：" + edgeId);
            require(!source.equals(target) && !start.equals(target) && !"end".equals(type(nodes.get(source))),
                    label + "含有方向无效的连线：" + edgeId);
            require(next.putIfAbsent(source, target) == null && previous.add(target), label + "只支持线性连线：" + edgeId);
            links.add(new Link(source, target));
        }
        Map<String, Integer> order = new LinkedHashMap<>();
        if (answer) {
            String last = start;
            for (String node = start; node != null; node = next.get(node)) {
                require(order.putIfAbsent(node, order.size()) == null, label + "不能含有环路");
                last = node;
            }
            require(order.size() == nodes.size() && "end".equals(type(nodes.get(last))), label + "须从开始节点依次连到结束节点");
        }
        return new TaskConfigGraph(start, nodes, links, startInputs(nodes.get(start), label), environment, order, label);
    }

    void requireSubgraphOf(TaskConfigGraph answer) {
        require(start.equals(answer.start), "模板与参考答案须使用相同的开始节点 ID");
        nodes.forEach((id, node) -> require(answer.nodes.containsKey(id) && type(node).equals(type(answer.nodes.get(id))),
                "模板节点 " + id + " 须与参考答案的节点 ID、类型一致"));
        links.forEach(link -> require(answer.links.contains(link), "模板连线须与参考答案一致：" + link.source + " → " + link.target));
        require(inputs.keySet().equals(answer.inputs.keySet()), "模板与参考答案的开始输入变量须一致");
        inputs.forEach((name, variable) -> {
            JsonNode reference = answer.inputs.get(name);
            require(variable.path("type").equals(reference.path("type"))
                            && variable.path("required").asBoolean(false) == reference.path("required").asBoolean(false),
                    "模板与参考答案的开始输入类型和必填状态须一致：" + name);
        });
    }

    void validateReferences(TaskConfigGraph answer) {
        nodes.forEach((id, node) -> scanReferences(node.path("data"), id, answer.order, predecessors(id, links)));
    }

    void validateStepReferences(String node, String field, JsonNode value, Set<Link> availableLinks) {
        // 学生画布的变量选择器只能选到已经通过连线到达的前置节点。
        String key = field.substring(field.lastIndexOf('.') + 1);
        scanField(key, value, node, order, predecessors(node, availableLinks));
    }

    private static Set<String> predecessors(String node, Set<Link> availableLinks) {
        Set<String> available = new HashSet<>();
        String current = node;
        while (true) {
            String target = current;
            String source = availableLinks.stream().filter(link -> link.target.equals(target))
                    .map(Link::source).findFirst().orElse(null);
            if (source == null || !available.add(source)) break;
            current = source;
        }
        return available;
    }

    private void scanReferences(JsonNode value, String node, Map<String, Integer> order, Set<String> available) {
        if (value.isObject()) {
            value.fields().forEachRemaining(field -> scanField(field.getKey(), field.getValue(), node, order, available));
        } else if (value.isArray()) {
            value.forEach(child -> scanReferences(child, node, order, available));
        } else if (value.isTextual()) {
            var matches = INLINE_SELECTOR.matcher(value.textValue());
            while (matches.find()) {
                // Dify 将检索上下文作为 LLM 节点自己的保留变量注入提示词。
                if ("context".equals(matches.group(1)) && "llm".equals(type(nodes.get(node)))) continue;
                String[] path = matches.group(1).split("\\.", -1);
                require(path.length >= 2 && !path[1].isBlank(), label + "节点 " + node + " 的内联变量格式不正确");
                validateSelector(path[0], path[1], node, order, available);
            }
        }
    }

    private void scanField(String key, JsonNode value, String node, Map<String, Integer> order, Set<String> available) {
        if (!SELECTOR_KEYS.contains(key)) {
            scanReferences(value, node, order, available);
            return;
        }
        require(value.isArray(), label + "节点 " + node + " 的变量引用须为数组");
        // LLM 在上下文或视觉关闭时也会序列化空的可选选择器。
        if ("variable_selector".equals(key) && value.isEmpty()) return;
        // 未填写的变量选择器可出现在初始模板。
        if (this.order.isEmpty() && (value.isEmpty() || value.size() == 2
                && "".equals(value.get(0).textValue()) && "".equals(value.get(1).textValue()))) return;
        require(value.size() >= 2, label + "节点 " + node + " 的变量引用至少包含节点和变量名");
        for (JsonNode part : value) id(part, label + "变量引用");
        validateSelector(value.get(0).textValue(), value.get(1).textValue(), node, order, available);
    }

    private void validateSelector(String source, String variable, String consumer, Map<String, Integer> order,
                                  Set<String> available) {
        String prefix = label + "节点 " + consumer + " 的变量引用 " + source + "." + variable;
        if ("sys".equals(source)) {
            require(SYSTEM_VARIABLES.contains(variable), prefix + "不存在");
        } else if ("env".equals(source)) {
            require(environment.contains(variable), prefix + "不存在");
        } else {
            require(available.contains(source) && order.get(source) < order.get(consumer), prefix + "须指向已连接或已存在的上游节点");
            boolean valid = switch (type(nodes.get(source))) {
                case "start" -> inputs.containsKey(variable);
                case "template-transform" -> "output".equals(variable);
                case "knowledge-retrieval" -> "result".equals(variable);
                case "llm" -> Set.of("text", "usage", "reasoning_content", "structured_output").contains(variable);
                default -> false;
            };
            require(valid, prefix + "不存在");
        }
    }

    static void rejectSensitiveData(JsonNode data) {
        rejectSensitiveData(data, null);
    }

    static void rejectSensitiveData(JsonNode data, String gradingDataset) {
        if (data.isObject()) {
            require(!"secret".equalsIgnoreCase(data.path("value_type").asText())
                            && !"secret".equalsIgnoreCase(data.path("type").asText()),
                    "任务配置不能携带密文变量");
            data.fields().forEachRemaining(entry -> {
                JsonNode value = entry.getValue();
                require(!RESERVED_KEYS.contains(entry.getKey()), "任务配置含有保留的 JSON 字段");
                String key = entry.getKey().toLowerCase(java.util.Locale.ROOT).replaceAll("[_-]", "");
                if (hasContent(value)) {
                    require(!CREDENTIAL_KEYS.contains(key), "任务配置不能包含凭据字段：" + entry.getKey());
                    require(!Set.of("datasetid", "datasetids").contains(key)
                                    || gradingDataset != null && "dataset_ids".equals(entry.getKey())
                                    && value.isArray() && value.size() == 1 && gradingDataset.equals(value.path(0).textValue()),
                            gradingDataset == null ? "任务配置不能直接绑定知识库资源" : "任务配置不能直接绑定其他知识库资源");
                }
                rejectSensitiveData(value, gradingDataset);
            });
        } else if (data.isArray()) {
            data.forEach(child -> rejectSensitiveData(child, gradingDataset));
        } else if (data.isTextual()) {
            require(!CREDENTIAL_LITERAL.matcher(data.textValue()).find(), "任务配置不能包含凭据内容");
        }
    }

    private static boolean hasContent(JsonNode value) {
        if (value.isNull()) return false;
        if (value.isTextual()) return !value.textValue().isBlank();
        return !value.isContainerNode() || !value.isEmpty();
    }

    private static Set<String> variableNames(JsonNode raw, String label, String kind) {
        if (raw.isMissingNode()) return Set.of();
        require(raw.isArray() && raw.size() <= 100, label + "的" + kind + "须为数组，最多 100 项");
        Set<String> names = new LinkedHashSet<>();
        raw.forEach(variable -> require(names.add(id(variable.path("name"), label + kind + "名称")), label + kind + "名称重复"));
        return names;
    }

    private static Map<String, JsonNode> startInputs(JsonNode startNode, String label) {
        JsonNode raw = startNode.path("data").path("variables");
        Map<String, JsonNode> inputs = new LinkedHashMap<>();
        if (raw.isMissingNode()) return inputs;
        require(raw.isArray() && raw.size() <= 50, label + "的开始输入须为数组，最多 50 项");
        raw.forEach(variable -> {
            String name = id(variable.path("variable"), label + "开始输入名称");
            require(inputs.putIfAbsent(name, variable) == null, label + "开始输入名称重复：" + name);
            require(!variable.has("required") || variable.path("required").isBoolean(), label + "开始输入的 required 须为布尔值");
        });
        return inputs;
    }

    static String id(JsonNode value, String label) {
        String id = requiredText(value, label, 255);
        require(id.equals(value.textValue()), label + "不能含有首尾空白");
        return id;
    }

    static String type(JsonNode node) {
        return node.path("data").path("type").asText("");
    }

    record Link(String source, String target) {}
}
