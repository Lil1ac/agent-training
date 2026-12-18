package com.agent.training.common.workflow.plan;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import java.util.regex.Pattern;

import static com.agent.training.common.workflow.plan.WorkflowCompiler.require;
import static com.agent.training.common.workflow.plan.WorkflowPlan.*;

/** 内置工具的签名和可移植的 MCP 调用约束。实际远端签名和凭据只在 Lab 的部署配置中。 */
public final class ToolCatalog {
    private ToolCatalog() {}

    public record Signature(String name, String description, Map<String, Kind> inputs, Map<String, Kind> outputs) {}
    private static final Map<String, Kind> TEXT = Map.of("text", Kind.TEXT);
    private static final Map<String, Kind> VALUE = Map.of("value", Kind.NUMBER);
    private static final List<Signature> TOOLS = java.util.stream.Stream.concat(java.util.stream.Stream.of(
            new Signature("text.split", "按分隔符拆分文本，空文本产生空列表",
                    Map.of("text", Kind.TEXT, "separator", Kind.TEXT), Map.of("items", Kind.TEXTS)),
            new Signature("text.join", "使用分隔符拼接文本列表",
                    Map.of("items", Kind.TEXTS, "separator", Kind.TEXT), TEXT),
            new Signature("text.length", "返回文本的 Unicode 码点数", TEXT, VALUE),
            new Signature("text.trim", "去掉文本两端的空白", TEXT, TEXT),
            new Signature("math.calculate", "计算两个数，op 可用 +、-、*、/",
                    Map.of("left", Kind.NUMBER, "right", Kind.NUMBER, "op", Kind.TEXT), VALUE)), PracticeTools.list().stream()).toList();

    public static List<Signature> list() { return TOOLS; }

    public static boolean external(String name) {
        return name != null && name.matches("mcp[.][a-z][a-z0-9-]{0,39}");
    }

    public static boolean usesExternalTool(Operation op) {
        return op instanceof Call call && external(call.tool().name())
                || op instanceof Agent agent && agent.tools().stream().anyMatch(ToolCatalog::external);
    }

    public static Signature signature(String name) {
        return TOOLS.stream().filter(tool -> tool.name().equals(name)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("未开放该工具"));
    }

    public record Call(Signature tool, Map<String, Value> arguments) implements Operation {
        public ObjectNode values(Map<String, JsonNode> upstream) {
            var values = JsonNodeFactory.instance.objectNode();
            arguments.forEach((name, source) -> values.set(name, source.read(upstream)));
            return values;
        }

        public ObjectNode invoke(Map<String, JsonNode> upstream) {
            return ToolCatalog.invoke(tool.name(), values(upstream));
        }
    }

    static Call bind(JsonNode data, NodeBindings bindings) {
        String selected = data.path("tool").asText();
        var args = data.path("arguments");
        if (external(selected)) return externalCall(selected, args, bindings);
        var tool = signature(selected);
        require(args.isObject() && args.size() == tool.inputs().size(), "请检查工具参数");
        var sources = new LinkedHashMap<String, Value>();
        tool.inputs().forEach((name, kind) -> {
            var value = args.path(name);
            if (value.isObject()) {
                require(value.size() == 1 && value.has("ref"), "工具引用格式错误");
                var ref = bindings.selector(value.get("ref"));
                require(ref.kind() == kind, "工具输入类型不匹配");
                sources.put(name, new Value(ref, null));
            } else {
                sources.put(name, new Value(null, checked(kind, value)));
            }
        });
        tool.outputs().forEach(bindings::declare);
        return new Call(tool, Map.copyOf(sources));
    }

    private static Call externalCall(String alias, JsonNode args, NodeBindings bindings) {
        require(args.isObject() && args.size() <= 8, "请检查第三方工具参数");
        var values = new LinkedHashMap<String, Value>();
        var inputs = new LinkedHashMap<String, Kind>();
        args.fields().forEachRemaining(item -> {
            String key = NodeBindings.fieldName(JsonNodeFactory.instance.textNode(item.getKey()));
            var value = item.getValue();
            if (value.isObject()) {
                require(value.size() == 1 && value.has("ref"), "工具变量请选择上游字段");
                var ref = bindings.selector(value.get("ref"));
                require(Set.of(Kind.TEXT, Kind.NUMBER, Kind.BOOLEAN).contains(ref.kind()), "第三方工具仅支持标量");
                inputs.put(key, ref.kind());
                values.put(key, new Value(ref, null));
            } else {
                Kind kind = value.isTextual() ? Kind.TEXT : value.isBoolean() ? Kind.BOOLEAN : Kind.NUMBER;
                inputs.put(key, kind);
                values.put(key, new Value(null, externalValue(kind, value)));
            }
        });
        bindings.declare("text", Kind.TEXT);
        return new Call(new Signature(alias, "", Map.copyOf(inputs), TEXT), Map.copyOf(values));
    }

    /** 模型产生的值也必须与注册类型完全匹配，不接受字符串到数值的隐式转换。 */
    public static JsonNode externalValue(Kind kind, JsonNode value) {
        require(value != null && (kind == Kind.TEXT && value.isTextual() && value.textValue().indexOf(0) < 0
                || kind == Kind.NUMBER && value.isNumber() && Double.isFinite(value.doubleValue())
                || kind == Kind.BOOLEAN && value.isBoolean()), "第三方工具需要已声明类型的参数");
        return Conditions.literal(kind, value);
    }

    private static JsonNode checked(Kind kind, JsonNode value) {
        if (kind == Kind.TEXTS) {
            require(value.isArray() && value.size() <= 32, "工具列表必须为不超过 32 项的文本数组");
            int size = 0;
            for (var item : value) {
                require(item.isTextual(), "列表中存在非文本项");
                size += item.textValue().length();
            }
            require(size <= 64000, "工具输入过长");
            return value;
        }
        if (kind == Kind.TEXT && value.isTextual() && value.textValue().length() <= 64000) return value;
        return Conditions.literal(kind, value);
    }

    /** Agent 的每次实际调用也走相同输入校验。缺少、多传或类型不符都不执行。 */
    public static ObjectNode invoke(String name, JsonNode args) {
        return invoke(name, args, null);
    }

    public static ObjectNode invoke(String name, JsonNode args, PracticeWorld world) {
        var fn = signature(name);
        require(args.isObject() && args.size() == fn.inputs().size(), "工具参数不匹配");
        var input = JsonNodeFactory.instance.objectNode();
        fn.inputs().forEach((key, type) -> input.set(key, checked(type, args.path(key))));
        var out = JsonNodeFactory.instance.objectNode();
        String text = input.path("text").asText();
        if (world != null) {
            String reply = world.invoke(name, text);
            if (reply != null) return out.put("text", reply);
        }
        String separator = input.path("separator").asText();
        require(separator.length() <= 64, "分隔符过长");
        switch (name) {
            case "text.split" -> {
                require(!separator.isEmpty(), "分隔符不能为空");
                var items = out.putArray("items");
                if (!text.isEmpty()) {
                    String[] parts = text.split(Pattern.quote(separator), 33);
                    require(parts.length <= 32, "最多拆分为 32 项");
                    for (var part : parts) items.add(part);
                }
            }
            case "text.join" -> {
                var join = new StringJoiner(separator);
                input.get("items").forEach(item -> join.add(item.textValue()));
                require(join.length() <= 64000, "合并内容过长");
                out.put("text", join.toString());
            }
            case "text.length" -> out.put("value", text.codePointCount(0, text.length()));
            case "text.trim" -> out.put("text", text.strip());
            case "math.calculate" -> out.set("value", calculate(input.get("left"), input.get("right"), input.get("op").asText()));
            default -> { return PracticeTools.invoke(name, text, out); }
        }
        return out;
    }

    static JsonNode calculate(JsonNode a, JsonNode b, String op) {
        BigDecimal x = a.decimalValue(), y = b.decimalValue();
        require(Set.of("+", "-", "*", "/").contains(op) && !(op.equals("/") && y.signum() == 0), "算术操作无效");
        var value = switch (op) {
            case "+" -> x.add(y);
            case "-" -> x.subtract(y);
            case "*" -> x.multiply(y);
            default -> x.divide(y, MathContext.DECIMAL64);
        };
        return Conditions.literal(Kind.NUMBER, JsonNodeFactory.instance.numberNode(value.stripTrailingZeros()));
    }
}
