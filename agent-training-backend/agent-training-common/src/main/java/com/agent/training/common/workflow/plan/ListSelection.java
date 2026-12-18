package com.agent.training.common.workflow.plan;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static com.agent.training.common.workflow.plan.WorkflowCompiler.require;
import static com.agent.training.common.workflow.plan.WorkflowPlan.*;

/** 标量列表的顺序是去重、稳定排序、截取。结果为新数组，其他后继仍读到原值。 */
public record ListSelection(Reference source, String order, boolean unique, int offset, int limit) implements Operation {
    static ListSelection compile(JsonNode data, NodeBindings bindings) {
        var source = bindings.selector(data.path("selector"));
        require(Set.of(Kind.TEXTS, Kind.NUMBERS, Kind.BOOLEANS).contains(source.kind()), "列表操作只接受标量数组");
        String order = data.path("order").asText("keep");
        require(Set.of("keep", "asc", "desc").contains(order) && (!data.has("unique") || data.path("unique").isBoolean())
                && (!data.has("offset") || data.path("offset").isInt()), "请检查列表操作配置");
        int offset = data.path("offset").asInt(0);
        require(offset >= 0 && offset <= 256, "列表偏移须在 0 至 256 之间");
        bindings.declare("result", source.kind());
        bindings.declare("length", Kind.NUMBER);
        return new ListSelection(source, order, data.path("unique").asBoolean(), offset,
                ContainerPlan.bounded(data, "limit", 32, 256));
    }

    public ObjectNode select(Map<String, JsonNode> inputs) {
        var raw = source.read(inputs);
        require(raw.isArray() && raw.size() <= 256, "列表输入过长");
        var values = new ArrayList<JsonNode>();
        var seen = new HashSet<Object>();
        for (var item : raw) {
            // 使 JSONB 回读后的 1、1.0 与科学计数写法保持同一数字语义。
            Object key = item.isNumber() ? item.decimalValue().stripTrailingZeros() : item;
            if (!unique || seen.add(key)) values.add(item);
        }
        if (!order.equals("keep")) {
            Comparator<JsonNode> comparator = switch (source.kind()) {
                case NUMBERS -> Comparator.comparing(JsonNode::decimalValue);
                case BOOLEANS -> Comparator.comparing(JsonNode::booleanValue);
                default -> Comparator.comparing(JsonNode::textValue);
            };
            values.sort(order.equals("asc") ? comparator : comparator.reversed());
        }
        var result = JsonNodeFactory.instance.objectNode();
        var out = result.putArray("result");
        values.stream().skip(offset).limit(limit).forEach(out::add);
        return result.put("length", out.size());
    }
}
