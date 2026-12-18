package com.agent.training.common.workflow.plan;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import static com.agent.training.common.workflow.plan.WorkflowCompiler.require;
import static com.agent.training.common.workflow.plan.WorkflowPlan.*;

/** 子图对父作用域只有一个输出。所有读操作使用本轮开始时的不可变视图。 */
public final class ContainerPlan {
    private ContainerPlan() {}

    public enum Marker implements Operation { ENTRY, BREAK }
    public sealed interface Block extends Operation permits Iteration, Loop {
        int limit();
        List<Step> steps();
    }

    public record Iteration(int limit, int parallelism, Reference items, Reference result,
                            List<Step> steps) implements Block {}

    public record Loop(int limit, Map<String, Value> initial, Conditions.Group until, List<Step> steps) implements Block {
        public ObjectNode start(Map<String, JsonNode> inputs) {
            var state = JsonNodeFactory.instance.objectNode();
            initial.forEach((name, value) -> state.set(name, value.read(inputs)));
            return state;
        }
    }

    public record Update(Reference target, String op, Value value) {}

    public record Assign(List<Update> changes) implements Operation {
        public ObjectNode evaluate(Map<String, JsonNode> inputs) {
            var patch = JsonNodeFactory.instance.objectNode();
            for (var change : changes) {
                var source = change.value().read(inputs);
                var updated = Set.of("+=", "-=", "*=", "/=").contains(change.op())
                        ? ToolCatalog.calculate(change.target().read(inputs), source, change.op().substring(0, 1)) : source;
                patch.set(change.target().field(), updated);
            }
            return patch;
        }
    }

    record Body(List<Step> steps, Map<String, Map<String, Kind>> fields) {}

    static Block compile(String id, String type, JsonNode data, NodeBindings outer,
                         Function<Map<String, Kind>, Body> compileBody) {
        var locals = new HashMap<String, Kind>();
        locals.put("index", Kind.NUMBER);
        if (type.equals("iteration")) {
            var source = outer.selector(data.path("iterator_selector"));
            locals.put("item", source.kind().element());
            int limit = bounded(data, "limit", 32, 32);
            require(!data.has("is_parallel") || data.get("is_parallel").isBoolean(), "迭代并行设置无效");
            int width = data.path("is_parallel").asBoolean() ? bounded(data, "parallel_nums", 4, 4) : 1;
            var body = compileBody.apply(locals);
            var inner = new NodeBindings(body.fields().keySet(), body.fields(), Set.of());
            var output = inner.selector(data.path("output_selector"));
            RouteCoverage.validate(body.steps(), output.node());
            var result = output.kind().array();
            require(result.wire().equalsIgnoreCase(data.path("output_type").asText(result.wire())),
                    "迭代输出和取值字段类型不匹配");
            outer.declare("output", result);
            return new Iteration(limit, width, source, output, body.steps());
        }
        int limit = bounded(data, "loop_count", 10, 32);
        var initial = new LinkedHashMap<String, Value>();
        for (var field : NodeBindings.list(data, "loop_variables", 12, true)) {
            var name = NodeBindings.fieldName(field.path("label"));
            require(!Set.of("loop_round", "exit", "index").contains(name), "循环变量使用了保留名称");
            var kind = switch (field.path("var_type").asText()) {
                case "number" -> Kind.NUMBER;
                case "boolean" -> Kind.BOOLEAN;
                case "string" -> Kind.TEXT;
                default -> throw new IllegalArgumentException("循环变量仅支持文本、布尔和数字");
            };
            outer.declare(name, kind);
            locals.put(name, kind);
            initial.put(name, value(outer, kind, field.path("value_type").asText("constant"), field.path("value")));
        }
        outer.declare("loop_round", Kind.NUMBER);
        outer.declare("exit", Kind.TEXT);
        var state = new NodeBindings(Set.of(id), Map.of(id, locals), Set.of());
        var until = data.has("break_conditions") ? Conditions.group(data, "break_conditions", state::selector)
                : new Conditions.Group(true, List.of());
        var body = compileBody.apply(locals);
        RouteCoverage.validate(body.steps(), null);
        return new Loop(limit, Map.copyOf(initial), until, body.steps());
    }

    static int bounded(JsonNode data, String key, int fallback, int max) {
        var value = data.path(key);
        if (value.isMissingNode()) return fallback;
        require(value.isIntegralNumber() && value.canConvertToInt() && value.asInt() >= 1 && value.asInt() <= max,
                key + " 必须为 1 至 " + max + " 的整数");
        return value.intValue();
    }

    static Assign assign(String parent, JsonNode data, NodeBindings bindings) {
        var seen = new HashSet<String>();
        var changes = new ArrayList<Update>();
        for (var item : NodeBindings.list(data, "items", 12, false)) {
            var target = bindings.selector(item.path("variable_selector"));
            require(parent.equals(target.node()) && !target.field().equals("index") && seen.add(target.field()),
                    "只能更新当前循环变量，且每轮每个变量最多写入一次");
            var op = item.path("operation").asText();
            require(Set.of("set", "over-write", "clear").contains(op)
                            || target.kind() == Kind.NUMBER && Set.of("+=", "-=", "*=", "/=").contains(op),
                    "赋值操作与类型不匹配");
            Value source;
            if (op.equals("clear")) {
                var factory = JsonNodeFactory.instance;
                source = new Value(null, switch (target.kind()) {
                    case TEXT -> factory.textNode("");
                    case BOOLEAN -> factory.booleanNode(false);
                    case NUMBER -> factory.numberNode(0);
                    default -> throw new IllegalArgumentException("无法清空此类型");
                });
            } else {
                source = value(bindings, target.kind(), item.path("input_type").asText("constant"), item.path("value"));
            }
            changes.add(new Update(target, op, source));
        }
        return new Assign(List.copyOf(changes));
    }

    private static Value value(NodeBindings bindings, Kind kind, String input, JsonNode raw) {
        if (input.equals("constant")) return new Value(null, Conditions.literal(kind, raw));
        require(input.equals("variable"), "变量绑定方式无效");
        var ref = bindings.selector(raw);
        require(ref.kind() == kind, "循环赋值类型不匹配");
        return new Value(ref, null);
    }
}
