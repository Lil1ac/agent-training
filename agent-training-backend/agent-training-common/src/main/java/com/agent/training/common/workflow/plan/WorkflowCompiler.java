package com.agent.training.common.workflow.plan;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import static com.agent.training.common.workflow.plan.WorkflowPlan.*;

/** Task 发布校验和 Lab 运行前检查共用同一套图语义，无网络、数据库或模型依赖。 */
public final class WorkflowCompiler {
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9_-]{1,128}");
    // 草稿可以缺少必填值，但保存到教学图中的参数必须属于该节点。运行和发布共用同一份契约。
    private static final Set<String> NODE_LAYOUT = Set.of("id", "data", "position", "parentId", "width", "height", "zIndex");
    private static final Set<String> SHARED_FIELDS = Set.of("type", "title", "desc");
    private static final Map<String, Set<String>> NODE_FIELDS = Map.ofEntries(
            Map.entry("start", Set.of("variables")),
            Map.entry("end", Set.of("outputs")),
            Map.entry("answer", Set.of("answer")),
            Map.entry("template-transform", Set.of("template", "variables")),
            Map.entry("knowledge-retrieval", Set.of("query_variable_selector", "dataset_id", "retrieval")),
            Map.entry("document-extractor", Set.of("dataset_id", "document_id")),
            Map.entry("llm", Set.of("model", "prompt_template", "context", "history_turns")),
            Map.entry("agent", Set.of("model", "instruction", "query", "tools", "max_steps", "history_turns", "context_bytes")),
            Map.entry("question-classifier", Set.of("model", "instruction", "query", "classes")),
            Map.entry("parameter-extractor", Set.of("model", "instruction", "query", "parameters")),
            Map.entry("http-request", Set.of("endpoint", "arguments")),
            Map.entry("tool", Set.of("tool", "arguments")),
            Map.entry("code", Set.of("language", "code", "variables", "outputs")),
            Map.entry("if-else", Set.of("cases")),
            Map.entry("variable-aggregator", Set.of("output_type", "variables")),
            Map.entry("list-operator", Set.of("selector", "input_type", "order", "unique", "offset", "limit")),
            Map.entry("iteration", Set.of("iterator_selector", "output_selector", "iterator_input_type", "output_type",
                    "is_parallel", "parallel_nums", "limit", "start_node_id")),
            Map.entry("loop", Set.of("loop_variables", "break_conditions", "logical_operator", "loop_count", "start_node_id")),
            Map.entry("assigner", Set.of("items")),
            Map.entry("iteration-start", Set.of()), Map.entry("loop-start", Set.of()), Map.entry("loop-end", Set.of()));
    private static final Set<String> GRAPH_FIELDS = Set.of("flowVersion", "nodes", "edges", "viewport");
    private static final Set<String> ENVELOPE_FIELDS = Set.of("flowVersion", "graph");
    private static final Set<String> EDGE_FIELDS = Set.of("id", "source", "target", "port", "zIndex");
    private static final Set<String> TERMINALS = Set.of("answer", "end");
    private final Map<String, WorkflowCompiler> children = new LinkedHashMap<>();
    private final String parent;
    private String scope;
    private final Map<String, JsonNode> nodes = new LinkedHashMap<>();
    private final Map<String, Set<String>> parents = new HashMap<>();
    private final Map<String, List<Inlet>> controls = new HashMap<>();
    private final Set<String> sources = new HashSet<>();

    private WorkflowCompiler() { this(null, "root"); }

    private WorkflowCompiler(String parent, String scope) {
        this.parent = parent;
        this.scope = scope;
    }

    public static WorkflowPlan compile(JsonNode root) {
        var compiler = new WorkflowCompiler();
        compiler.load(root);
        return compiler.compile();
    }

    public static WorkflowPlan compileChat(JsonNode root) {
        var plan = compile(chatGraph(root));
        require(plan.steps().get(plan.steps().size() - 1).operation() instanceof Answer,
                "多轮聊天必须连接到回答节点");
        return plan;
    }

    /** 只有任务模式能启用聊天。query 只在编译副本中声明，原图与图修订保持不变。 */
    public static JsonNode chatGraph(JsonNode root) {
        require(root != null && root.isObject(), "聊天图必须为对象");
        JsonNode copy = root.deepCopy();
        var graph = copy.has("graph") ? copy.path("graph") : copy;
        for (var node : graph.path("nodes")) {
            var data = node.path("data");
            require(!"end".equals(data.path("type").asText()), "多轮聊天请使用回答节点");
            if (!"start".equals(data.path("type").asText())) continue;
            require(!data.has("variables") || data.path("variables").isArray(), "开始节点的变量必须是列表");
            var fields = ((com.fasterxml.jackson.databind.node.ObjectNode) data).withArray("variables");
            for (var item : fields) {
                require(!"query".equals(item.path("variable").asText()), "聊天的 query 为保留字段");
            }
            fields.addObject().put("type", "paragraph").put("variable", "query").put("required", true).put("max_length", 8000);
        }
        return copy;
    }

    /** 教学底图允许预留待填的节点和连线。运行时必须编译为完整图。 */
    public static List<String> validateTemplate(JsonNode root) {
        var compiler = new WorkflowCompiler();
        compiler.load(root);
        var order = compiler.sort();
        for (var child : compiler.children.values()) order.addAll(child.sort());
        return List.copyOf(order);
    }

    private void load(JsonNode root) {
        require(root != null && root.isObject(), "工作流必须为对象");
        // 教师任务使用带版本的外层对象，画布内部也能直接编译节点和连线。
        var graph = root.has("graph") ? root.path("graph") : root;
        require(!(root.has("graph") && (root.has("nodes") || root.has("edges"))) && !graph.has("graph"),
                "工作流包含多份图定义");
        for (var scope : root == graph ? List.of(root) : List.of(root, graph)) {
            var allowed = scope == graph ? GRAPH_FIELDS : ENVELOPE_FIELDS;
            scope.fieldNames().forEachRemaining(field ->
                    require(allowed.contains(field), "工作流包含不支持的配置项：" + field));
            require(!scope.has("flowVersion") || "training.flow/1".equals(scope.path("flowVersion").asText()),
                    "当前服务不支持此工作流格式版本");
        }
        var raw = graph.path("nodes");
        require(raw.isArray() && !raw.isEmpty() && raw.size() <= 32, "Java 工作流须包含 1 至 32 个节点");
        var owners = new HashMap<String, WorkflowCompiler>();
        for (var node : raw) {
            String id = node.path("id").asText();
            var data = node.path("data");
            String type = data.path("type").asText();
            require(node.path("id").isTextual() && ID.matcher(id).matches() && !owners.containsKey(id),
                    "节点 ID 缺失、重复或格式无效");
            node.fieldNames().forEachRemaining(field -> require(NODE_LAYOUT.contains(field),
                    "节点 " + id + " 包含不支持的字段：" + field));
            var fields = NODE_FIELDS.get(type);
            require(fields != null, "工作流不支持此节点类型");
            data.fieldNames().forEachRemaining(field -> require(SHARED_FIELDS.contains(field) || fields.contains(field),
                    "节点 " + id + " 包含不支持的配置项：" + field));
            if ("agent".equals(type)) require(id.length() <= 96, "Agent 节点 ID 过长");
            String owner = ownerOf(node);
            WorkflowCompiler target = this;
            if (owner != null) {
                require(id.length() <= 96, "容器内的节点 ID 过长");
                target = children.computeIfAbsent(owner, key -> new WorkflowCompiler(key, null));
            }
            target.nodes.put(id, data);
            target.parents.put(id, new LinkedHashSet<>());
            target.controls.put(id, new ArrayList<>());
            owners.put(id, target);
        }
        require(nodes.keySet().stream().filter(id -> type(id).equals("start")).count() == 1
                && nodes.keySet().stream().filter(id -> TERMINALS.contains(type(id))).count() <= 1,
                "Java 工作流必须有唯一开始节点，结束与回答节点最多保留一个");
        for (var entry : children.entrySet()) {
            String id = entry.getKey();
            require(nodes.containsKey(id) && Set.of("iteration", "loop").contains(type(id)),
                    "子节点必须属于同一层的迭代或循环容器");
            entry.getValue().scope = type(id);
        }
        for (var node : raw) {
            var id = node.path("id").asText();
            var target = owners.get(id);
            String type = target.type(id);
            boolean valid = switch (type) {
                case "start", "end", "answer", "iteration", "loop" -> target == this;
                case "iteration-start" -> target.scope.equals("iteration");
                case "loop-start", "loop-end", "assigner" -> target.scope.equals("loop");
                default -> true;
            };
            require(valid, "节点类型与所在容器不符");
        }
        var edges = graph.path("edges");
        require(edges.isArray() && edges.size() <= 128, "请检查工作流连线数量");
        for (var edge : edges) {
            String from = edge.path("source").asText();
            String to = edge.path("target").asText();
            require(edge.path("source").isTextual() && edge.path("target").isTextual()
                    && owners.containsKey(from) && owners.get(from) == owners.get(to), "连线失效或跨越了容器边界");
            owners.get(from).connect(edge, from, to);
        }
    }

    /** 容器归属只由图上的 parentId 决定，避免执行计划与画布各自采用不同的父节点。 */
    public static String ownerOf(JsonNode node) {
        var parent = node.get("parentId");
        if (parent == null) return null;
        require(parent.isTextual() && ID.matcher(parent.textValue()).matches(), "子节点所属容器无效");
        return parent.textValue();
    }

    private void connect(JsonNode edge, String from, String to) {
        edge.fieldNames().forEachRemaining(key -> require(EDGE_FIELDS.contains(key), "连线包含不支持的配置项：" + key));
        require(!edge.has("port") || edge.get("port").isTextual(), "连线端口格式无效");
        String port = edge.path("port").asText("source");
        require(Set.of("if-else", "question-classifier").contains(type(from)) ? ID.matcher(port).matches() && !port.equals("source")
                : port.equals("source"), "请检查连线的分支出口");
        var inlet = new Inlet(from, port);
        require(!controls.get(to).contains(inlet), "工作流存在重复的连线");
        controls.get(to).add(inlet);
        parents.get(to).add(from);
        require(!Set.of("end", "answer", "loop-end").contains(type(from))
                && !Set.of("start", "loop-start", "iteration-start").contains(type(to)), "开始或结束节点的连线方向错误");
        sources.add(from);
    }

    private String type(String id) { return nodes.get(id).path("type").asText(); }

    private List<String> sort() {
        var pending = new LinkedHashSet<>(nodes.keySet());
        var order = new ArrayList<String>();
        while (!pending.isEmpty()) {
            var ready = pending.stream().filter(id -> java.util.Collections.disjoint(parents.get(id), pending)).toList();
            require(!ready.isEmpty(), "工作流存在环");
            order.addAll(ready);
            pending.removeAll(ready);
        }
        return order;
    }

    private WorkflowPlan compile() {
        var steps = build(Map.of(), null).steps();
        RouteCoverage.validate(steps, null);
        require(WorkflowPlan.instances(steps) <= WorkflowPlan.MAX_INSTANCES, "展开后的执行计划过大，请降低轮数或迭代上限");
        return new WorkflowPlan(steps);
    }

    private ContainerPlan.Body build(Map<String, Map<String, Kind>> outer, NodeBindings enclosing) {
        var steps = new ArrayList<Step>();
        Map<String, Set<String>> ancestors = new HashMap<>();
        Map<String, Map<String, Kind>> schema = new HashMap<>(outer);
        Map<String, Map<String, Kind>> own = new HashMap<>();
        String entry = parent == null ? "start" : scope + "-start";
        require(nodes.keySet().stream().filter(id -> type(id).equals(entry)).count() == 1, "每个作用域必须有唯一入口");
        for (String id : sort()) {
            String type = type(id);
            var direct = parents.get(id);
            require(entry.equals(type) == direct.isEmpty(), "请从本作用域的开始节点连接所有节点");
            if (parent == null) require(TERMINALS.contains(type) != sources.contains(id), "请将所有路径连到同一个结束或回答节点");
            var reachable = new HashSet<>(direct);
            reachable.addAll(outer.keySet());
            direct.forEach(source -> reachable.addAll(ancestors.get(source)));
            ancestors.put(id, reachable);
            var data = nodes.get(id);
            var bindings = new NodeBindings(reachable, schema, direct);
            Operation operation = switch (type) {
                case "loop", "iteration" -> {
                    var child = children.get(id);
                    require(child != null && child.nodes.size() > 1, "请为容器添加入口及子节点");
                    yield ContainerPlan.compile(id, type, data, bindings, locals -> {
                        var visible = new HashMap<String, Map<String, Kind>>();
                        reachable.forEach(source -> visible.put(source, schema.get(source)));
                        visible.put(id, Map.copyOf(locals));
                        var body = child.build(visible, bindings);
                        require(!data.hasNonNull("start_node_id") || body.steps().get(0).id().equals(data.path("start_node_id").asText()),
                                "容器的入口节点不匹配");
                        return body;
                    });
                }
                case "iteration-start", "loop-start" -> ContainerPlan.Marker.ENTRY;
                case "loop-end" -> ContainerPlan.Marker.BREAK;
                case "assigner" -> ContainerPlan.assign(parent, data, bindings);
                default -> bindings.compile(type, data);
            };
            if (enclosing != null) {
                for (var source : bindings.reads()) {
                    if (!source.equals(parent) && outer.containsKey(source)) enclosing.capture(source);
                }
            }
            schema.put(id, bindings.outputs());
            own.put(id, bindings.outputs());
            var title = data.path("title").asText(type);
            require(title.length() <= 256, "节点标题过长");
            steps.add(new Step(id, type, title, bindings.dependencies(), controls.get(id), bindings.reads(), operation));
        }
        return new ContainerPlan.Body(List.copyOf(steps), Map.copyOf(own));
    }

    static void require(boolean valid, String message) {
        if (!valid) throw new IllegalArgumentException(message);
    }
}
