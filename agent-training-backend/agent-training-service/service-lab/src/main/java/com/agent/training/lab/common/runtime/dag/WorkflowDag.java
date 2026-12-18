package com.agent.training.lab.common.runtime.dag;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.Executor;

/** 仅编排服务端注册的节点。计划可共享，每次运行的变量、就绪队列和输出独立。 */
public final class WorkflowDag {
    private final List<Node> order;
    private final boolean failFast;

    @FunctionalInterface
    public interface Action {
        JsonNode invoke(Map<String, JsonNode> inputs) throws Exception;
    }

    /** 画布位置和执行实例分离。同一个节点在不同轮次有不同的持久化键。 */
    public record Location(String source, String owner, Integer index, String phase, Integer turn) {
        public Location(String source) { this(source, null, null, null, null); }
    }

    public record Node(String id, String revision, List<String> dependencies, boolean reusable, Location location,
                       java.util.function.Predicate<Map<String, JsonNode>> enabled, Action action) {
        public Node(String id, String revision, List<String> dependencies, boolean reusable, Action action) {
            this(id, revision, dependencies, reusable, new Location(id), inputs -> true, action);
        }
        public Node {
            if (id == null || id.isBlank() || revision == null || revision.isBlank()) {
                throw new IllegalArgumentException("节点标识和配置版本不能为空");
            }
            dependencies = List.copyOf(dependencies);
            if (new HashSet<>(dependencies).size() != dependencies.size()) {
                throw new IllegalArgumentException("节点依赖重复");
            }
            Objects.requireNonNull(enabled);
            Objects.requireNonNull(action);
        }
    }

    public enum Status {
        EXECUTED, REUSED, FAILED, UNSUPPORTED, BUSY, UNKNOWN, BLOCKED, SKIPPED;

        public boolean succeeded() {
            return this == EXECUTED || this == REUSED;
        }
    }

    /** 只允许固定的公开提示进入轨迹，不透传远端异常或学生脚本内容。 */
    public enum Problem {
        SCRIPT_SYNTAX("脚本语法错误，请检查语句和缩进"),
        SCRIPT_ENTRY("请定义可调用的 main(inputs) 入口"),
        SCRIPT_FAILED("脚本运行异常，请检查输入和计算逻辑"),
        SCRIPT_INPUT("脚本输入类型或大小超出限制"),
        SCRIPT_OUTPUT("脚本须返回与声明字段和类型一致的对象"),
        SCRIPT_LIMIT("脚本输出过大，请缩小返回内容"),
        SCRIPT_DEADLINE("脚本执行超时，已终止本次计算"),
        SCRIPT_DISABLED("执行服务或语言镜像不可用，请联系平台管理员"),
        AGENT_CONTEXT("Agent 上下文空间不足，请缩短目标或调大上下文上限"),
        AGENT_READ("只能回读本次 Agent 已压缩的工具结果，且不能重复读取同一位置"),
        TOOL_FAILED("第三方工具未能完成请求，请检查工具参数和可用性");

        private final String hint;
        Problem(String hint) { this.hint = hint; }
        public String hint() { return hint; }
    }

    /** 只有可信的能力适配器可以区分启动前拒绝、已知失败和无法确认的终态。 */
    public static final class NodeFailure extends RuntimeException {
        private final Status status;
        private final Problem problem;
        private final int line;

        public NodeFailure(Status status) { this(status, null); }
        public NodeFailure(Status status, Problem problem) { this(status, problem, 0); }
        public NodeFailure(Status status, Problem problem, int line) {
            this.problem = problem;
            this.line = line;
            if (status != Status.BUSY && status != Status.FAILED && status != Status.UNSUPPORTED && status != Status.UNKNOWN) {
                throw new IllegalArgumentException("无效的节点异常");
            }
            this.status = status;
        }

        public Status status() { return status; }
        public Problem problem() { return problem; }
        public int line() { return line; }
    }

    public record Entry(String fingerprint, JsonNode output) {
        public Entry {
            output = output.deepCopy();
        }

        public JsonNode output() { return output.deepCopy(); }
    }

    public record Checkpoint(String scope, Map<String, Entry> entries) {
        public Checkpoint {
            entries = Map.copyOf(entries);
        }
    }

    public record Trace(Status status, long elapsedMillis, Problem problem,
                        @JsonInclude(JsonInclude.Include.NON_DEFAULT) int line) {
        public Trace(Status status, long elapsedMillis) { this(status, elapsedMillis, null, 0); }
        public String hint() {
            if (problem == null) return null;
            return (line > 0 ? "第 " + line + " 行，" : "") + problem.hint();
        }
    }

    public record Result(Map<String, Trace> nodes, Checkpoint checkpoint, Map<String, JsonNode> outputs) {
        public Result {
            nodes = Collections.unmodifiableMap(new LinkedHashMap<>(nodes));
            outputs = snapshot(outputs);
        }

        public Map<String, JsonNode> outputs() { return snapshot(outputs); }

        private static Map<String, JsonNode> snapshot(Map<String, JsonNode> source) {
            var copy = new LinkedHashMap<String, JsonNode>();
            source.forEach((id, value) -> copy.put(id, value.deepCopy()));
            return Collections.unmodifiableMap(copy);
        }

        public JsonNode output(String id) {
            JsonNode value = outputs.get(id);
            return value == null ? null : value.deepCopy();
        }
    }

    public WorkflowDag(List<Node> nodes) { this(nodes, 32, false); }

    /** 已在编译器限制用户节点数，内部只允许展开到固定的最坏实例数。 */
    public static WorkflowDag expanded(List<Node> nodes) {
        return new WorkflowDag(nodes, com.agent.training.common.workflow.plan.WorkflowPlan.MAX_INSTANCES, true);
    }

    private WorkflowDag(List<Node> nodes, int limit, boolean failFast) {
        this.failFast = failFast;
        if (nodes.isEmpty() || nodes.size() > limit) throw new IllegalArgumentException("执行计划需要 1 至 " + limit + " 个节点");
        var pending = new LinkedHashMap<String, Node>();
        for (var node : nodes) {
            if (pending.putIfAbsent(node.id(), node) != null) throw new IllegalArgumentException("节点标识重复");
        }
        for (var node : nodes) {
            if (!pending.keySet().containsAll(node.dependencies())) throw new IllegalArgumentException("节点引用缺失");
        }
        // 在分发任何有成本的调用之前完成全图校验，包括不连通分支中的环。
        var sorted = new ArrayList<Node>();
        while (!pending.isEmpty()) {
            var ready = pending.values().stream().filter(node -> Collections.disjoint(node.dependencies(), pending.keySet()))
                    .toList();
            if (ready.isEmpty()) throw new IllegalArgumentException("节点依赖存在环");
            ready.forEach(node -> pending.remove(node.id()));
            sorted.addAll(ready);
        }
        order = List.copyOf(sorted);
    }

    public Result run(Executor executor, String scope, Checkpoint previous, Duration budget) {
        return run(executor, scope, previous, budget, NodeJournal.NONE);
    }

    public Result run(Executor executor, String scope, Checkpoint previous, Duration budget, NodeJournal journal) {
        if (scope == null || scope.isBlank() || budget.isNegative() || budget.isZero()) {
            throw new IllegalArgumentException("缺少复用范围或运行时限");
        }
        Map<String, Entry> entries = previous != null && scope.equals(previous.scope()) ? previous.entries() : Map.of();
        return new DagRun(order, executor, entries, Objects.requireNonNull(journal), failFast).run(scope, budget);
    }

    /** 使用长度前缀区分字段边界，防止不同的配置组合产生相同的拼接串。 */
    public static String fingerprint(String... fields) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            for (var field : fields) {
                byte[] bytes = field.getBytes(StandardCharsets.UTF_8);
                digest.update(java.nio.ByteBuffer.allocate(4).putInt(bytes.length).array());
                digest.update(bytes);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException(unavailable);
        }
    }
}
