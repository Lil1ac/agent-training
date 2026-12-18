package com.agent.training.lab.common.runtime.student;

import com.agent.training.common.workflow.plan.ContainerPlan;
import com.agent.training.common.workflow.plan.WorkflowPlan;
import com.agent.training.lab.common.runtime.dag.WorkflowDag;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Predicate;

import static com.agent.training.common.workflow.plan.WorkflowPlan.*;
import static com.agent.training.lab.common.runtime.dag.WorkflowDag.*;

/** 有界展开到同一调度器，不允许容器工作线程阻塞等待同一池中的子任务。 */
final class StudentProgram {
    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;
    private final String scope;
    private final BiFunction<Step, Map<String, JsonNode>, JsonNode> execute;
    private final AgentTurns turns;
    private final List<Node> nodes = new ArrayList<>();

    StudentProgram(String scope, BiFunction<Step, Map<String, JsonNode>, JsonNode> execute, AgentTurns turns) {
        this.turns = turns;
        this.scope = scope;
        this.execute = execute;
    }

    WorkflowDag expand(WorkflowPlan plan) {
        for (var step : plan.steps()) {
            if (step.operation() instanceof ContainerPlan.Block block) expand(step, block);
            else add(step, step.id(), new Location(step.id()), step.dependencies(), step::active, inputs -> inputs);
        }
        return WorkflowDag.expanded(nodes);
    }

    private void add(Step step, String id, Location location, List<String> dependencies,
                     Predicate<Map<String, JsonNode>> enabled,
                     java.util.function.UnaryOperator<Map<String, JsonNode>> local) {
        if (step.operation() instanceof Agent agent) {
            turns.expand(nodes, scope, agent, id, location, dependencies, enabled, local);
            return;
        }
        nodes.add(new Node(id, key(id, step.type()), dependencies, false, location,
                enabled, values -> execute.apply(step, local.apply(values))));
    }

    private String key(String id, String type) { return fingerprint(ENGINE_VERSION, scope, id, type); }

    private void expand(Step owner, ContainerPlan.Block block) {
        String name = owner.id();
        var collect = new ArrayList<>(owner.dependencies());
        var rounds = new ArrayList<String>();
        int width = block instanceof ContainerPlan.Iteration each ? each.parallelism() : 1;
        for (int index = 0; index < block.limit(); index++) {
            int ordinal = index;
            String entry = ":" + name + ":" + index;
            String done = entry + ":done";
            // 每个槽位只等待上一个使用该槽的子图结束，快慢分支不会打乱输出顺序。
            String prior = index < width ? null : rounds.get(index - width);
            var deps = new ArrayList<>(owner.dependencies());
            if (prior != null) deps.add(prior);
            nodes.add(new Node(entry, key(entry, "entry"), deps, false, null,
                    inputs -> owner.active(inputs) && active(block, ordinal, prior, inputs),
                    inputs -> begin(block, ordinal, prior, inputs)));

            var ids = new LinkedHashMap<String, String>();
            ids.put(name, entry);
            var barrier = new ArrayList<String>();
            barrier.add(entry);
            for (var child : block.steps()) {
                if (child.operation() == ContainerPlan.Marker.ENTRY) {
                    ids.put(child.id(), entry);
                    continue;
                }
                String id = child.id() + "@" + ordinal;
                ids.put(child.id(), id);
                var aliases = new LinkedHashMap<String, String>();
                for (var dep : child.dependencies()) aliases.put(dep, ids.getOrDefault(dep, dep));
                var parents = new LinkedHashSet<>(aliases.values());
                parents.add(entry);
                add(child, id, new Location(child.id(), name, ordinal, null, null), List.copyOf(parents),
                        inputs -> inputs.containsKey(entry) && child.active(project(aliases, inputs)),
                        inputs -> project(aliases, inputs));
                barrier.add(id);
            }
            nodes.add(new Node(done, key(done, "barrier"), barrier, false, null, inputs -> inputs.containsKey(entry),
                    inputs -> commit(name, block, ordinal, project(ids, inputs))));
            rounds.add(done);
            collect.add(done);
        }
        nodes.add(new Node(name, key(name, owner.type()), collect, false, new Location(name), owner::active,
                inputs -> collect(block, rounds, inputs)));
    }

    private static Map<String, JsonNode> project(Map<String, String> ids, Map<String, JsonNode> inputs) {
        var local = new LinkedHashMap<String, JsonNode>();
        ids.forEach((logical, key) -> {
            if (inputs.containsKey(key)) local.put(logical, inputs.get(key));
        });
        return local;
    }

    private boolean active(ContainerPlan.Block block, int index, String prior, Map<String, JsonNode> inputs) {
        if (block instanceof ContainerPlan.Iteration each) {
            var source = each.items().read(inputs);
            return source.size() > each.limit() ? index == 0 : index < source.size();
        }
        return prior == null || inputs.containsKey(prior) && !inputs.get(prior).has("exit");
    }

    private ObjectNode begin(ContainerPlan.Block block, int index, String prior, Map<String, JsonNode> inputs) {
        if (block instanceof ContainerPlan.Iteration each) {
            var source = each.items().read(inputs);
            if (!source.isArray() || source.size() > each.limit()) throw new NodeFailure(Status.FAILED);
            var item = source.get(index);
            if (each.items().kind() == Kind.PASSAGES) item = item.path("content");
            return JSON.objectNode().put("index", index).set("item", item);
        }
        var loop = (ContainerPlan.Loop) block;
        var state = prior == null ? loop.start(inputs) : (ObjectNode) inputs.get(prior).deepCopy();
        state.remove("loop_round");
        return state.put("index", index);
    }

    private ObjectNode commit(String id, ContainerPlan.Block block, int index, Map<String, JsonNode> local) {
        if (block instanceof ContainerPlan.Iteration each) {
            return JSON.objectNode().set("value", each.result().read(local));
        }
        var loop = (ContainerPlan.Loop) block;
        ObjectNode state = local.get(id).deepCopy();
        boolean stop = false;
        for (var child : loop.steps()) {
            var output = local.get(child.id());
            if (output == null) continue;
            if (child.operation() instanceof ContainerPlan.Assign) state.setAll((ObjectNode) output);
            if (child.operation() == ContainerPlan.Marker.BREAK) stop = true;
        }
        if (stop) state.put("exit", "break");
        else if (loop.until().matches(Map.of(id, state))) state.put("exit", "condition");
        else if (index + 1 == loop.limit()) state.put("exit", "limit");
        state.remove("index");
        return state.put("loop_round", index + 1);
    }

    private JsonNode collect(ContainerPlan.Block block, List<String> rounds, Map<String, JsonNode> inputs) {
        if (block instanceof ContainerPlan.Iteration) {
            var list = JSON.arrayNode();
            for (var key : rounds) if (inputs.containsKey(key)) list.add(inputs.get(key).get("value"));
            return JSON.objectNode().set("output", list);
        }
        for (var key : rounds) if (inputs.containsKey(key) && inputs.get(key).has("exit")) return inputs.get(key);
        throw new NodeFailure(Status.FAILED);
    }
}
