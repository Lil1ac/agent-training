package com.agent.training.common.workflow.plan;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.agent.training.common.workflow.plan.WorkflowCompiler.require;
import static com.agent.training.common.workflow.plan.WorkflowPlan.*;

/** 脚本只接收显式选择的变量。输入输出按相同的有限类型系统校验，禁止透传任意嵌套对象。 */
public record SandboxCode(String language, String code, Map<String, Reference> variables,
                          Map<String, Kind> outputs) implements Operation {
    public static final List<String> LANGUAGES = List.of("python3", "javascript");

    static SandboxCode compile(JsonNode data, NodeBindings bindings) {
        String language = data.path("language").asText();
        require(LANGUAGES.contains(language), "请选择数值表达式、Python 或 JavaScript");
        String code = NodeBindings.text(data.path("code"), 16384, false);
        var variables = new LinkedHashMap<String, Reference>();
        for (var item : NodeBindings.list(data, "variables", 16, true)) {
            String name = NodeBindings.fieldName(item.path("variable"));
            var ref = bindings.selector(item.path("value_selector"));
            require(ref.kind() != Kind.PASSAGES && variables.putIfAbsent(name, ref) == null,
                    "脚本变量不能重名，只能引用标量或标量数组");
        }
        var outputs = new LinkedHashMap<String, Kind>();
        for (var item : NodeBindings.list(data, "outputs", 16, false)) {
            String name = NodeBindings.fieldName(item.path("name"));
            Kind kind = Arrays.stream(Kind.values()).filter(k -> k != Kind.PASSAGES
                    && k.wire().equals(item.path("type").textValue())).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("脚本仅支持文本、数字、布尔及其数组"));
            require(!Set.of("usage", "branch").contains(name) && outputs.putIfAbsent(name, kind) == null,
                    "脚本输出不能重名或使用保留字段");
            bindings.declare(name, kind);
        }
        return new SandboxCode(language, code, Map.copyOf(variables), Map.copyOf(outputs));
    }

    public ObjectNode inputs(Map<String, JsonNode> upstream) {
        var result = JsonNodeFactory.instance.objectNode();
        variables.forEach((name, ref) -> {
            var value = ref.read(upstream);
            check(ref.kind(), value);
            result.set(name, value);
        });
        return result;
    }

    public ObjectNode validate(JsonNode result) {
        require(result != null && result.isObject() && result.size() == outputs.size(), "脚本输出字段与声明不一致");
        outputs.forEach((name, kind) -> check(kind, result.path(name)));
        return (ObjectNode) result;
    }

    private static void check(Kind kind, JsonNode value) {
        boolean valid = switch (kind) {
            case TEXT -> value.isTextual() && value.textValue().length() <= 64000 && value.textValue().indexOf(0) < 0;
            case NUMBER -> value.isNumber() && Double.isFinite(value.doubleValue())
                    && value.decimalValue().precision() <= 32 && value.decimalValue().scale() >= -32
                    && value.decimalValue().scale() <= 32;
            case BOOLEAN -> value.isBoolean();
            case TEXTS, NUMBERS, BOOLEANS -> {
                if (!value.isArray() || value.size() > 256) yield false;
                value.forEach(item -> check(kind.element(), item));
                yield true;
            }
            default -> false;
        };
        require(valid, "脚本字段类型或大小与声明不一致");
    }
}
