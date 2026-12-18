package com.agent.training.task.service;

import com.agent.training.common.workflow.plan.WorkflowCompiler;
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

/** 模板可预留待填节点和连线。平台 DAG 的类型、作用域与路径由共用编译器校验。 */
record TaskConfigGraph(String start, Map<String, JsonNode> nodes, Set<Link> links, Map<String, JsonNode> inputs,
                      Map<String, Integer> order, String label) {
    private static final Set<String> GRAPH_FIELDS = Set.of("graph", "flowVersion");
    private static final Set<String> SELECTOR_KEYS = Set.of("value_selector", "variable_selector", "query_variable_selector");
    private static final Set<String> CREDENTIAL_KEYS = Set.of("apikey", "authorization", "accesstoken", "refreshtoken",
            "password", "secret", "clientsecret", "privatekey", "token", "credentials", "accesskey", "secretkey");
    private static final Set<String> RESERVED_KEYS = Set.of("__proto__", "prototype", "constructor");
    private static final Pattern INLINE_SELECTOR = Pattern.compile("\\{\\{#([^#{}]+)#}}");
    private static final Pattern CREDENTIAL_LITERAL = Pattern.compile(
            "(?i)-----BEGIN [A-Z ]*PRIVATE KEY-----|\\bBearer\\s+[-A-Za-z0-9._~+/=]{12,}|"
                    + "\\b(?:sk-(?:proj-)?[A-Za-z0-9_-]{20,}|ghp_[A-Za-z0-9]{20,})\\b");

    static TaskConfigGraph read(JsonNode payload, boolean answer, Set<String> warnings) {
        String label = answer ? "参考答案图" : "学生模板图";
        fields(payload, GRAPH_FIELDS, label);
        JsonNode graph = payload.path("graph");
        JsonNode rawNodes = graph.path("nodes");
        JsonNode rawEdges = graph.path("edges");
        require(rawNodes.isArray() && !rawNodes.isEmpty() && rawNodes.size() <= 32, label + "须有 1 到 32 个节点");
        require(rawEdges.isArray() && rawEdges.size() <= 128, label + "的连线须为数组且数量不能超过上限");
        Map<String, JsonNode> nodes = new LinkedHashMap<>();
        Set<String> edgeIds = new HashSet<>();
        Set<Link> links = new LinkedHashSet<>();
        String start = null;
        int endCount = 0;
        for (JsonNode node : rawNodes) {
            String id = id(node.path("id"), label + "节点 ID");
            require(nodes.putIfAbsent(id, node) == null, label + "节点 ID 重复：" + id);
            String type = type(node);
            if ("start".equals(type)) {
                require(start == null, label + "只能有一个开始节点");
                start = id;
            }
            if (Set.of("end", "answer").contains(type)) endCount++;
            if (Set.of("llm", "agent", "question-classifier", "parameter-extractor").contains(type)) {
                JsonNode model = node.path("data").path("model");
                String provider = model.path("provider").asText("").strip();
                String name = model.path("name").asText("").strip();
                warnings.add(provider.isEmpty() || name.isEmpty()
                        ? "模型节点 " + id + " 尚未配置模型，请在试运行前选择平台模型。"
                        : "模型节点 " + id + " 依赖模型 " + provider + " / " + name + "，请确认学生可用后试运行。");
            }
        }
        require(start != null, label + "缺少开始节点");
        require(answer ? endCount == 1 : endCount <= 1, label + "的结束节点数量不正确");
        for (JsonNode edge : rawEdges) {
            String edgeId = !edge.has("id") ? "@" + edgeIds.size() : id(edge.path("id"), label + "连线 ID");
            String source = id(edge.path("source"), label + "连线起点");
            String target = id(edge.path("target"), label + "连线终点");
            require(edgeIds.add(edgeId), label + "连线 ID 重复：" + edgeId);
            require(nodes.containsKey(source) && nodes.containsKey(target), label + "连线引用了不存在的节点：" + edgeId);
            require(!source.equals(target) && !start.equals(target) && !Set.of("end", "answer").contains(type(nodes.get(source))),
                    label + "含有方向无效的连线：" + edgeId);
            String port = edge.path("port").asText("source");
            links.add(new Link(source, target, port));
        }
        Map<String, Integer> order = new LinkedHashMap<>();
        try {
            var sorted = WorkflowCompiler.validateTemplate(payload);
            if (answer) sorted.forEach(id -> order.put(id, order.size()));
        } catch (IllegalArgumentException invalid) {
            throw new com.agent.training.common.exception.BusinessException("bad_request", invalid.getMessage());
        }
        return new TaskConfigGraph(start, nodes, links, startInputs(nodes.get(start), label), order, label);
    }

    void requireSubgraphOf(TaskConfigGraph answer) {
        require(start.equals(answer.start), "模板与参考答案须使用相同的开始节点 ID");
        nodes.forEach((id, node) -> require(answer.nodes.containsKey(id) && type(node).equals(type(answer.nodes.get(id)))
                        && java.util.Objects.equals(WorkflowCompiler.ownerOf(node), WorkflowCompiler.ownerOf(answer.nodes.get(id))),
                "模板节点 " + id + " 须与参考答案的节点 ID、类型一致"));
        links.forEach(link -> require(answer.links.contains(link), "模板连线须与参考答案一致：" + link.source + " → " + link.target));
        requireSameInputs(answer);
    }

    /** 自由作答允许不同图结构，但两张画布必须都能接收题面规定的输入。 */
    void requireSameInputs(TaskConfigGraph answer) {
        require(inputs.keySet().equals(answer.inputs.keySet()), "模板与参考答案的开始输入变量须一致");
        inputs.forEach((name, variable) -> {
            JsonNode reference = answer.inputs.get(name);
            require(variable.path("type").equals(reference.path("type"))
                            && variable.path("required").asBoolean(false) == reference.path("required").asBoolean(false),
                    "模板与参考答案的开始输入类型和必填状态须一致：" + name);
        });
    }

    void validateReferences() {
        nodes.forEach((id, node) -> scanReferences(node.path("data"), id, available(id, links)));
    }

    private Set<String> available(String node, Set<Link> links) {
        var result = predecessors(node, links);
        var owner = WorkflowCompiler.ownerOf(nodes.get(node));
        if (owner != null) {
            result.add(owner);
            result.addAll(predecessors(owner, links));
        }
        // 容器在内部有状态变量，完成一轮后才能读到该轮的子图输出。
        if (Set.of("iteration", "loop").contains(type(nodes.get(node)))) {
            result.add(node);
            nodes.forEach((id, child) -> { if (node.equals(WorkflowCompiler.ownerOf(child))) result.add(id); });
        }
        return result;
    }

    void validateStepReferences(String node, String field, JsonNode value, Set<Link> availableLinks) {
        // 学生画布的变量选择器只能选到已经通过连线到达的前置节点。
        String key = field.substring(field.lastIndexOf('.') + 1);
        scanField(key, value, node, available(node, availableLinks));
    }

    private static Set<String> predecessors(String node, Set<Link> availableLinks) {
        Set<String> available = new HashSet<>();
        var pending = new java.util.ArrayDeque<String>();
        pending.add(node);
        while (!pending.isEmpty()) {
            String target = pending.remove();
            for (Link link : availableLinks) {
                if (link.target.equals(target) && available.add(link.source)) pending.add(link.source);
            }
        }
        return available;
    }

    private void scanReferences(JsonNode value, String node, Set<String> available) {
        if (value.isObject()) {
            value.fields().forEachRemaining(field -> scanField(field.getKey(), field.getValue(), node, available));
        } else if (value.isArray()) {
            value.forEach(child -> scanReferences(child, node, available));
        } else if (value.isTextual()) {
            var matches = INLINE_SELECTOR.matcher(value.textValue());
            while (matches.find()) {
                // context 由模型节点绑定到已选择的检索输出。
                if ("context".equals(matches.group(1)) && "llm".equals(type(nodes.get(node)))) continue;
                String[] path = matches.group(1).split("\\.", -1);
                require(path.length >= 2 && !path[1].isBlank(), label + "节点 " + node + " 的内联变量格式不正确");
                validateSelector(path[0], path[1], node, available);
            }
        }
    }

    private void scanField(String key, JsonNode value, String node, Set<String> available) {
        if (!SELECTOR_KEYS.contains(key) && !Set.of("ref", "iterator_selector", "output_selector").contains(key)
                && !("selector".equals(key) && "list-operator".equals(type(nodes.get(node))))) {
            scanReferences(value, node, available);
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
        validateSelector(value.get(0).textValue(), value.get(1).textValue(), node, available);
    }

    private void validateSelector(String source, String variable, String consumer, Set<String> available) {
        String prefix = label + "节点 " + consumer + " 的变量引用 " + source + "." + variable;
        // 此处只校验演练步骤的可见性，字段名、类型和分支可达性统一由编译器判断。
        require(available.contains(source), prefix + "须指向已连接或已存在的上游节点");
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
                    require(!Set.of("datasetid", "documentid").contains(key)
                                    || gradingDataset != null && "dataset_id".equals(entry.getKey())
                                    && gradingDataset.equals(value.textValue()),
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

    record Link(String source, String target, String port) {}
}
