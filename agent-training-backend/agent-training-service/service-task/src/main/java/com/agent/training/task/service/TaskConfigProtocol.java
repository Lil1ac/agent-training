package com.agent.training.task.service;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import static com.agent.training.task.service.TaskConfigGraph.id;
import static com.agent.training.task.service.TaskConfigGraph.type;
import static com.agent.training.task.service.TaskConfigImportService.fields;
import static com.agent.training.task.service.TaskConfigImportService.optionalText;
import static com.agent.training.task.service.TaskConfigImportService.require;
import static com.agent.training.task.service.TaskConfigImportService.requiredText;

/** 按实际画布操作检查步骤顺序，防止把学生卡在无法完成的步骤。 */
final class TaskConfigProtocol {
    private static final String DATASET_ID = "data.dataset_id";
    private static final Set<String> STEP_FIELDS = Set.of("stepId", "index", "title", "guide", "policy", "validators");
    private static final Set<String> POLICY_FIELDS = Set.of("allowMoveNode", "allowDeleteNode", "allowEditNodeIds",
            "targetNodeId", "allowConnect", "editableFields");
    private static final Set<String> NODE_VALIDATOR = Set.of("type", "nodeId", "nodeType", "message");
    private static final Set<String> EDGE_VALIDATOR = Set.of("type", "sourceNodeId", "targetNodeId",
            "sourceNodeType", "targetNodeType", "sourceHandle", "message");
    private static final Set<String> FIELD_VALIDATOR = Set.of("type", "nodeId", "nodeType", "fieldPath", "equalsTo", "message");
    // 与学生画布允许修改的字段保持一致。
    private static final Map<String, Set<String>> EDITABLE_FIELDS = Map.ofEntries(
            Map.entry("start", Set.of("data.variables")),
            Map.entry("end", Set.of("data.outputs")),
            Map.entry("template-transform", Set.of("data.template", "data.variables")),
            Map.entry("knowledge-retrieval", Set.of(DATASET_ID, "data.query_variable_selector",
                    "data.retrieval.top_k", "data.retrieval.reranking_enable",
                    "data.retrieval.reranking_model", "data.retrieval.reranking_model.id",
                    "data.retrieval.search_method")),
            Map.entry("llm", Set.of("data.model", "data.model.name", "data.model.completion_params.temperature",
                    "data.context.enabled", "data.context.variable_selector", "data.prompt_template")),
            Map.entry("if-else", Set.of("data.cases")),
            Map.entry("variable-aggregator", Set.of("data.output_type", "data.variables")),
            Map.entry("iteration", Set.of("data.iterator_selector", "data.output_selector", "data.limit",
                    "data.is_parallel", "data.parallel_nums")),
            Map.entry("loop", Set.of("data.loop_count", "data.loop_variables", "data.break_conditions", "data.logical_operator")),
            Map.entry("assigner", Set.of("data.items")),
            Map.entry("tool", Set.of("data.tool", "data.arguments")),
            Map.entry("http-request", Set.of("data.endpoint", "data.arguments")),
            Map.entry("agent", Set.of("data.model", "data.instruction", "data.query", "data.tools", "data.max_steps", "data.context_bytes")),
            Map.entry("question-classifier", Set.of("data.model", "data.instruction", "data.query", "data.classes")),
            Map.entry("parameter-extractor", Set.of("data.model", "data.instruction", "data.query", "data.parameters")),
            Map.entry("list-operator", Set.of("data.selector", "data.order", "data.unique", "data.offset", "data.limit")),
            Map.entry("code", Set.of("data.code", "data.variables", "data.language", "data.outputs")),
            Map.entry("answer", Set.of("data.answer")),
            Map.entry("document-extractor", Set.of("data.dataset_id", "data.document_id")));

    private TaskConfigProtocol() {}

    static void validate(JsonNode protocol, TaskConfigGraph template, TaskConfigGraph answer, Set<String> warnings) {
        fields(protocol, Set.of("mode", "version", "steps"), "步骤协议");
        require("STANDARD".equals(protocol.path("mode").textValue()), "步骤协议 mode 须为 STANDARD");
        require("v1".equals(protocol.path("version").textValue()), "步骤协议 version 须为 v1");
        JsonNode steps = protocol.path("steps");
        require(steps.isArray() && steps.size() <= 50, "步骤协议 steps 须为数组，最多 50 项");
        Set<String> availableNodes = new LinkedHashSet<>(template.nodes().keySet());
        Set<TaskConfigGraph.Link> availableLinks = new LinkedHashSet<>(template.links());
        if (steps.isEmpty()) {
            warnings.add("没有配置标准演练步骤，教师可在创建草稿后补充。");
            return;
        }

        Set<String> stepIds = new HashSet<>();
        Set<EditedField> edited = new HashSet<>();
        for (int index = 0; index < steps.size(); index++) {
            JsonNode step = steps.get(index);
            String label = "第 " + (index + 1) + " 步";
            fields(step, STEP_FIELDS, label);
            require(stepIds.add(id(step.path("stepId"), label + " ID")), label + "的 stepId 重复");
            require(step.path("index").isIntegralNumber() && step.path("index").canConvertToInt()
                    && step.path("index").intValue() == index + 1, label + "的 index 须等于 " + (index + 1));
            requiredText(step.path("title"), label + "标题", 255);
            optionalText(step.path("guide"), label + "操作说明", 10_000, "");
            JsonNode policy = step.path("policy");
            validatePolicy(policy, answer, label);
            JsonNode validators = step.path("validators");
            require(validators.isArray() && validators.size() <= 50, label + "的 validators 须为数组，最多 50 项");

            // 同一步允许先添加节点、再接线并配置节点，阶段顺序由实际操作约束决定。
            Set<String> added = new LinkedHashSet<>();
            for (JsonNode validator : validators) {
                if (!"NODE_EXISTS".equals(validator.path("type").textValue())) continue;
                fields(validator, NODE_VALIDATOR, label + "节点校验");
                String node = answerNode(validator.path("nodeId"), answer, label);
                requireMatchingType(validator.path("nodeType"), node, answer, label);
                if (!availableNodes.contains(node)) {
                    require(type(answer.nodes().get(node)).equals(validator.path("nodeType").textValue())
                                    && node.equals(policy.path("targetNodeId").textValue()),
                            label + "新增节点须配置 nodeType 及对应的 policy.targetNodeId：" + node);
                    added.add(node);
                }
            }
            require(added.size() <= 1, label + "最多新增一个节点");
            availableNodes.addAll(added);

            for (JsonNode validator : validators) {
                if (!"EDGE_EXISTS".equals(validator.path("type").textValue())) continue;
                fields(validator, EDGE_VALIDATOR, label + "连线校验");
                TaskConfigGraph.Link link = answerLink(validator, answer, label);
                require(availableNodes.contains(link.source()) && availableNodes.contains(link.target()),
                        label + "连线需要先添加端点：" + link.source() + " → " + link.target());
                requireMatchingType(validator.path("sourceNodeType"), link.source(), answer, label);
                requireMatchingType(validator.path("targetNodeType"), link.target(), answer, label);
                availableLinks.add(link);
            }

            for (JsonNode validator : validators) {
                String kind = id(validator.path("type"), label + "校验类型");
                require(Set.of("NODE_EXISTS", "EDGE_EXISTS", "FIELD_EQUALS").contains(kind), label + "有不支持的校验类型：" + kind);
                optionalText(validator.path("message"), label + "校验提示", 1_000, "");
                if (!"FIELD_EQUALS".equals(kind)) continue;
                fields(validator, FIELD_VALIDATOR, label + "字段校验");
                String node = answerNode(validator.path("nodeId"), answer, label);
                requireMatchingType(validator.path("nodeType"), node, answer, label);
                require(availableNodes.contains(node), label + "配置字段前需要先添加节点：" + node);
                String path = fieldPath(validator.path("fieldPath"), label);
                JsonNode target = readField(answer.nodes().get(node), path);
                JsonNode expected = validator.path("equalsTo");
                String nodeType = type(answer.nodes().get(node));
                // 知识库 ID 与环境绑定，便携参考图可留空。缺少 equalsTo 时，运行时仍要求学生选库。
                boolean resourceField = ("knowledge-retrieval".equals(nodeType) && DATASET_ID.equals(path))
                        || ("document-extractor".equals(nodeType) && Set.of(DATASET_ID, "data.document_id").contains(path));
                boolean unbound = resourceField && (expected.isMissingNode() || expected.isNull())
                        && (target.isMissingNode() || target.isTextual() && target.textValue().isBlank());
                require(matches(target, expected) || unbound,
                        label + "的校验与参考答案不一致：" + node + "." + path);
                EditedField key = new EditedField(node, path);
                if (!edited.contains(key) && !matches(readField(template.nodes().get(node), path), expected)) {
                    require("data.title".equals(path) || EDITABLE_FIELDS.getOrDefault(nodeType, Set.of()).contains(path),
                            label + "的字段在学生画布中不可编辑：" + node + "." + path);
                    requireEditable(policy, node, path, label);
                    answer.validateStepReferences(node, path, target, availableLinks);
                    edited.add(key);
                }
            }
        }
        if (!availableNodes.containsAll(answer.nodes().keySet()) || !availableLinks.containsAll(answer.links())) {
            warnings.add("标准演练步骤没有覆盖参考答案的所有节点或连线，请检查学生完成步骤后能否运行。");
        }
    }

    private static void validatePolicy(JsonNode policy, TaskConfigGraph answer, String label) {
        if (policy.isMissingNode()) return;
        fields(policy, POLICY_FIELDS, label + "编辑策略");
        for (String key : Set.of("allowMoveNode", "allowDeleteNode")) {
            require(!policy.has(key) || policy.path(key).isBoolean(), label + "的 " + key + " 须为布尔值");
        }
        if (policy.has("targetNodeId")) answerNode(policy.path("targetNodeId"), answer, label);
        if (policy.has("allowEditNodeIds")) {
            JsonNode allowed = policy.path("allowEditNodeIds");
            require(allowed.isArray(), label + "的可编辑节点须为数组");
            allowed.forEach(node -> answerNode(node, answer, label));
        }
        if (policy.has("editableFields")) {
            JsonNode editable = policy.path("editableFields");
            require(editable.isObject(), label + "的可编辑字段须为对象");
            editable.fields().forEachRemaining(entry -> {
                require(answer.nodes().containsKey(entry.getKey()), label + "的可编辑字段引用了不存在的节点：" + entry.getKey());
                require(entry.getValue().isArray(), label + "的可编辑字段路径须为数组");
                entry.getValue().forEach(path -> fieldPath(path, label));
            });
        }
        if (policy.has("allowConnect")) {
            JsonNode links = policy.path("allowConnect");
            require(links.isArray(), label + "的可编辑连线须为数组");
            links.forEach(link -> {
                fields(link, Set.of("sourceNodeId", "targetNodeId", "sourceHandle"), label + "可编辑连线");
                answerLink(link, answer, label);
            });
        }
    }

    private static String answerNode(JsonNode rawId, TaskConfigGraph answer, String label) {
        String node = id(rawId, label + "节点 ID");
        require(answer.nodes().containsKey(node), label + "引用了参考答案中不存在的节点：" + node);
        return node;
    }

    private static TaskConfigGraph.Link answerLink(JsonNode validator, TaskConfigGraph answer, String label) {
        String source = answerNode(validator.path("sourceNodeId"), answer, label);
        String target = answerNode(validator.path("targetNodeId"), answer, label);
        var candidates = answer.links().stream().filter(link -> link.source().equals(source) && link.target().equals(target)
                && (!validator.has("sourceHandle") || link.port().equals(validator.path("sourceHandle").textValue()))).toList();
        require(!candidates.isEmpty(), label + "引用了参考答案中不存在的连线：" + source + " → " + target);
        require(candidates.size() == 1, label + "的连线有多个分支，请指定 sourceHandle");
        var link = candidates.get(0);
        if (!"source".equals(link.port())) {
            ((com.fasterxml.jackson.databind.node.ObjectNode) validator).put("sourceHandle", link.port());
        }
        return link;
    }

    private static void requireMatchingType(JsonNode value, String node, TaskConfigGraph answer, String label) {
        require(value.isMissingNode() || type(answer.nodes().get(node)).equals(value.textValue()),
                label + "的节点类型与参考答案不一致：" + node);
    }

    private static void requireEditable(JsonNode policy, String node, String field, String label) {
        boolean editableNode = false;
        for (JsonNode allowed : policy.path("allowEditNodeIds")) {
            if (node.equals(allowed.textValue())) editableNode = true;
        }
        require(editableNode, label + "须允许学生编辑节点：" + node);
        for (JsonNode path : policy.path("editableFields").path(node)) {
            String parent = path.textValue();
            if (field.equals(parent) || field.startsWith(parent + ".")) return;
        }
        require(false, label + "须允许学生编辑字段：" + node + "." + field);
    }

    private static String fieldPath(JsonNode raw, String label) {
        String path = id(raw, label + "字段路径");
        require(path.matches("data(\\.[A-Za-z0-9_-]+)+"), label + "的字段路径须以 data. 开头");
        for (String part : path.split("\\.")) {
            require(!Set.of("__proto__", "constructor", "prototype").contains(part), label + "含有保留的字段路径");
        }
        return path;
    }

    private static JsonNode readField(JsonNode node, String path) {
        JsonNode value = node == null ? com.fasterxml.jackson.databind.node.MissingNode.getInstance() : node;
        for (String part : path.split("\\.")) value = value.path(part);
        return value;
    }

    private static boolean matches(JsonNode actual, JsonNode expected) {
        if (actual.isMissingNode() || actual.isNull()) return false;
        if (expected.isMissingNode() || expected.isNull()) {
            if (actual.isTextual()) return !actual.textValue().isBlank();
            return !actual.isContainerNode() || !actual.isEmpty();
        }
        if (actual.isTextual() && expected.isTextual()) {
            return actual.textValue().replace("\r\n", "\n").strip()
                    .equalsIgnoreCase(expected.textValue().replace("\r\n", "\n").strip());
        }
        return actual.equals(expected);
    }

    private record EditedField(String node, String path) {}
}
