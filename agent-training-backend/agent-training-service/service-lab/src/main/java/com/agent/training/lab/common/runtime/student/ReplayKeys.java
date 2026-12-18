package com.agent.training.lab.common.runtime.student;

import com.agent.training.common.workflow.plan.*;
import com.agent.training.lab.common.runtime.dag.WorkflowDag;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectWriter;
import com.fasterxml.jackson.databind.SerializationFeature;

import java.util.*;

import static com.agent.training.common.workflow.plan.WorkflowPlan.*;
import static com.agent.training.lab.common.runtime.dag.WorkflowDag.fingerprint;

/** 只对冻结快照求值，不能为生成缓存键再次解析资源或请求模型。 */
final class ReplayKeys {
    private static final String FORMAT = "training.replay/1";
    private final Map<String, String> keys = new HashMap<>();
    private final ObjectWriter canonical;
    private final Map<String, Map<String, Object>> data = new HashMap<>();
    private final StudentRunStore.Claim claim;

    ReplayKeys(ObjectMapper json, WorkflowPlan plan, StudentRunStore.Claim claim) {
        this.claim = claim;
        canonical = json.writer(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS);
        if (claim.chat().active()) return;
        var graph = claim.graph();
        var body = graph.get("graph") instanceof Map<?, ?> inner ? inner : graph;
        if (!(body.get("nodes") instanceof List<?> nodes)) return;
        for (var raw : nodes) {
            if (!(raw instanceof Map<?, ?> node) || !(node.get("data") instanceof Map<?, ?> values)) continue;
            var fields = new LinkedHashMap<String, Object>();
            values.forEach((key, value) -> fields.put(key.toString(), value));
            fields.remove("title");
            fields.remove("desc");
            data.put(String.valueOf(node.get("id")), fields);
        }
        // 编译器已按依赖排序。只要祖先不能复用，该分支的后继即使得到相同输出也必须再执行。
        for (var step : plan.steps()) {
            if (!safe(step) || !keys.keySet().containsAll(step.dependencies())) continue;
            var parts = new ArrayList<String>();
            parts.add(FORMAT);
            parts.add(ENGINE_VERSION);
            describe(step, parts);
            for (var id : step.dependencies()) parts.add(keys.get(id));
            if (step.operation() instanceof ContainerPlan.Block block) {
                // 容器内的循环状态和并行槽有跨轮依赖。按整个子图失效，按具体轮次取值。
                for (var child : block.steps()) describe(child, parts);
            }
            keys.put(step.id(), fingerprint(parts.toArray(String[]::new)));
        }
    }

    private boolean safe(Step step) {
        var op = step.operation();
        if (!data.containsKey(step.id())) return false;
        if (op instanceof ContainerPlan.Block block) return block.steps().stream().allMatch(this::safe);
        if (op instanceof Start start) return start.variables().stream().noneMatch(Input::attachment);
        if (op instanceof ToolCatalog.Call call) return !ToolCatalog.external(call.tool().name());
        // 明确选择基线才沿用旧模型样本。新操作类型默认禁止跨次执行复用。
        return op instanceof Template || op instanceof NumericExpression || op instanceof ListSelection
                || op instanceof Chat || op instanceof StructuredModel || op instanceof Retrieval
                || op instanceof Conditions.Choice || op instanceof Merge || op instanceof End || op instanceof Answer
                || op instanceof ContainerPlan.Assign || op instanceof ContainerPlan.Marker;
    }

    private void describe(Step step, List<String> parts) {
        try {
            parts.add(step.id());
            parts.add(canonical.writeValueAsString(data.get(step.id())));
            parts.add(canonical.writeValueAsString(step.control()));
            parts.add(canonical.writeValueAsString(step.dependencies()));
            parts.add(canonical.writeValueAsString(claim.bindings().models().get(step.id())));
            if (step.operation() instanceof Start) parts.add(canonical.writeValueAsString(claim.inputs()));
            if (step.operation() instanceof Retrieval retrieval) {
                parts.add(Objects.requireNonNull(claim.bindings().corpora().get(retrieval.dataset())));
            }
        } catch (JsonProcessingException invalid) {
            throw new IllegalArgumentException("工作流节点无法生成复用标识", invalid);
        }
    }

    String key(WorkflowDag.Node node, String localKey) {
        var location = node.location();
        var digest = keys.get(location.owner() == null ? location.source() : location.owner());
        return digest == null ? localKey : fingerprint(digest, node.id());
    }
}
