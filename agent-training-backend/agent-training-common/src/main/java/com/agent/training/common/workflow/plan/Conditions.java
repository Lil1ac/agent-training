package com.agent.training.common.workflow.plan;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import static com.agent.training.common.workflow.plan.WorkflowCompiler.require;
import static com.agent.training.common.workflow.plan.WorkflowPlan.*;

/** IF 与 Loop 共用强类型条件。只在编译期解析比较值，运行时不解释表达式或脚本。 */
public final class Conditions {
    private Conditions() {}

    public record Choice(List<Branch> branches) implements Operation {
        public String select(Map<String, JsonNode> inputs) {
            for (var branch : branches) if (branch.when().matches(inputs)) return branch.port();
            return "false";
        }
    }

    public record Branch(String port, Group when) {}

    public record Group(boolean all, List<Test> tests) {
        public boolean matches(Map<String, JsonNode> inputs) {
            if (tests.isEmpty()) return false;
            for (var test : tests) if (test.matches(inputs) != all) return !all;
            return all;
        }
    }

    public record Test(Reference source, String operator, JsonNode expected) {
        boolean matches(Map<String, JsonNode> inputs) {
            var value = source.read(inputs);
            if (operator.equals("empty") || operator.equals("not empty")) {
                boolean empty = value.isTextual() ? value.asText().isEmpty() : value.isEmpty();
                return operator.equals("empty") == empty;
            }
            if (operator.equals("contains") || operator.equals("not contains")) {
                return operator.equals("contains") == value.textValue().contains(expected.textValue());
            }
            int cmp = source.kind() == Kind.NUMBER ? value.decimalValue().compareTo(expected.decimalValue())
                    : value.equals(expected) ? 0 : 1;
            return switch (operator) {
                case "is", "=", "==" -> cmp == 0;
                case "is not", "!=", "≠" -> cmp != 0;
                case "<" -> cmp < 0;
                case ">" -> cmp > 0;
                case "<=", "≤" -> cmp <= 0;
                case ">=", "≥" -> cmp >= 0;
                default -> throw new IllegalStateException("条件操作符未编译");
            };
        }
    }

    static Choice choice(JsonNode data, Function<JsonNode, Reference> lookup) {
        var result = new ArrayList<Branch>();
        var ports = new HashSet<String>();
        for (var item : NodeBindings.list(data, "cases", 8, false)) {
            var id = item.path("case_id");
            require(id.isTextual() && id.asText().matches("[a-zA-Z0-9_-]{1,128}")
                    && !Set.of("source", "false").contains(id.asText()) && ports.add(id.asText()), "条件分支出口无效或重名");
            result.add(new Branch(id.asText(), group(item, "conditions", lookup)));
        }
        return new Choice(List.copyOf(result));
    }

    static Group group(JsonNode data, String field, Function<JsonNode, Reference> lookup) {
        var join = data.path("logical_operator").asText("and");
        require(join.equals("and") || join.equals("or"), "条件组合仅支持 and 或 or");
        var tests = new ArrayList<Test>();
        for (var item : NodeBindings.list(data, field, 12, "break_conditions".equals(field))) {
            var source = lookup.apply(item.path("variable_selector"));
            var op = item.path("comparison_operator").asText();
            var value = item.path("value");
            switch (op) {
                case "empty", "not empty" -> {
                    require(source.kind() == Kind.TEXT || source.kind().wire().startsWith("array["), "该变量不支持判空");
                    tests.add(new Test(source, op, null));
                    continue;
                }
                case "contains", "not contains" -> require(source.kind() == Kind.TEXT, "包含条件需要文本");
                case "<", ">", "<=", ">=", "≤", "≥" -> require(source.kind() == Kind.NUMBER, "大小比较需要数字");
                case "is", "=", "==", "!=", "≠", "is not" -> { }
                default -> throw new IllegalArgumentException("不支持该条件操作符");
            }
            tests.add(new Test(source, op, literal(source.kind(), value)));
        }
        return new Group(join.equals("and"), List.copyOf(tests));
    }

    static JsonNode literal(Kind type, JsonNode raw) {
        if (type == Kind.TEXT && raw.isTextual() && raw.textValue().length() <= 4000) return raw;
        if (type == Kind.BOOLEAN && (raw.isTextual() || raw.isBoolean())
                && Set.of("true", "false").contains(raw.asText())) {
            return JsonNodeFactory.instance.booleanNode(raw.asBoolean());
        }
        if (type == Kind.NUMBER && (raw.isNumber() || raw.isTextual()) && raw.asText().length() <= 64) {
            try {
                var value = new BigDecimal(raw.asText());
                if (value.precision() <= 32 && value.scale() >= -32 && value.scale() <= 32) {
                    return JsonNodeFactory.instance.numberNode(value);
                }
            } catch (NumberFormatException ignored) {
                // 非法值不回显到日志或接口。
            }
        }
        throw new IllegalArgumentException("常量与变量类型不匹配或超出范围");
    }
}
