package com.agent.training.common.workflow.plan;

import com.fasterxml.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.*;

import static com.agent.training.common.workflow.plan.WorkflowCompiler.require;
import static com.agent.training.common.workflow.plan.WorkflowPlan.*;

/**
 * training.expr/1 仅处理声明过的数值和四则、取余。编译期固定指令序列和引用，
 * 运行时不解析字符串，也没有对象访问、循环、函数调用或加载脚本的入口。
 */
public final class NumericExpression implements Operation {
    private final List<Instruction> code;
    private record Instruction(char operator, Reference ref, BigDecimal value) {}

    private NumericExpression(List<Instruction> code) { this.code = List.copyOf(code); }

    static NumericExpression compile(JsonNode data, NodeBindings bindings) {
        require("training.expr/1".equals(data.path("language").asText())
                && !data.has("outputs"), "代码节点只支持 training.expr/1 数值表达式");
        var variables = new HashMap<String, Reference>();
        for (var item : NodeBindings.list(data, "variables", 16, true)) {
            String name = NodeBindings.fieldName(item.path("variable"));
            var ref = bindings.selector(item.path("value_selector"));
            require(name.matches("[A-Za-z_][A-Za-z0-9_]*") && ref.kind() == Kind.NUMBER
                            && variables.putIfAbsent(name, ref) == null,
                    "表达式变量须为不重名的英文标识符，并绑定数字");
        }
        bindings.declare("result", Kind.NUMBER);
        return new Parser(NodeBindings.text(data.path("code"), 512, false), variables).compile();
    }

    public BigDecimal evaluate(Map<String, JsonNode> inputs) {
        var stack = new ArrayDeque<BigDecimal>();
        for (var step : code) {
            if (step.ref() != null) {
                var value = step.ref().read(inputs);
                require(value.isNumber() && Double.isFinite(value.doubleValue()), "表达式需要数字输入");
                stack.push(bounded(value.decimalValue()));
            } else if (step.value() != null) stack.push(step.value());
            else if (step.operator() == '~') stack.push(stack.pop().negate());
            else {
                var b = stack.pop();
                var a = stack.pop();
                require((step.operator() != '/' && step.operator() != '%') || b.signum() != 0, "除数不能为零");
                stack.push(bounded(switch (step.operator()) {
                    case '+' -> a.add(b);
                    case '-' -> a.subtract(b);
                    case '*' -> a.multiply(b);
                    case '/' -> a.divide(b, MathContext.DECIMAL64);
                    case '%' -> a.remainder(b);
                    default -> throw new IllegalStateException("无效的运算符");
                }));
            }
        }
        return stack.pop();
    }

    private static BigDecimal bounded(BigDecimal value) {
        require(value.precision() <= 32 && value.scale() >= -32 && value.scale() <= 32, "表达式数字超出范围");
        return value;
    }

    private static final class Parser {
        private final String source;
        private final Map<String, Reference> symbols;
        private final Set<String> used = new HashSet<>();
        private final List<Instruction> code = new ArrayList<>();
        private int cursor;

        Parser(String source, Map<String, Reference> symbols) {
            this.source = source;
            this.symbols = symbols;
        }

        NumericExpression compile() {
            expression(0, 0);
            require(peek() == -1, "表达式含有未识别的字符");
            require(used.equals(symbols.keySet()), "请移除未使用的表达式变量");
            require(code.size() <= 128, "表达式最多 128 条指令");
            return new NumericExpression(code);
        }

        // 左结合。递归只来自括号、一元负号与更高优先级，长加法链不会增加解析深度。
        private void expression(int min, int depth) {
            require(depth <= 24, "表达式嵌套过深");
            int first = peek();
            if (first == '(') {
                cursor++;
                expression(0, depth + 1);
                require(peek() == ')', "请补齐表达式括号");
                cursor++;
            } else if (first == '-') {
                cursor++;
                expression(3, depth + 1);
                code.add(new Instruction('~', null, null));
            } else if (digit(first)) {
                int start = cursor++;
                while (digit(current())) cursor++;
                if (current() == '.') {
                    cursor++;
                    require(digit(current()), "小数点后缺少数字");
                    while (digit(current())) cursor++;
                }
                code.add(new Instruction(' ', null, bounded(new BigDecimal(source.substring(start, cursor)))));
            } else {
                int start = cursor;
                while (letter(current()) || digit(current())) cursor++;
                String name = source.substring(start, cursor);
                require(symbols.containsKey(name), "表达式缺少操作数或变量未声明");
                used.add(name);
                code.add(new Instruction(' ', symbols.get(name), null));
            }
            while (true) {
                int op = peek();
                int priority = switch (op) {
                    case '+', '-' -> 1;
                    case '*', '/', '%' -> 2;
                    default -> -1;
                };
                if (priority < min) return;
                cursor++;
                expression(priority + 1, depth + 1);
                code.add(new Instruction((char) op, null, null));
            }
        }

        private static boolean digit(int c) { return c >= '0' && c <= '9'; }
        private static boolean letter(int c) { return c == '_' || c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z'; }
        private int current() { return cursor < source.length() ? source.charAt(cursor) : -1; }

        private int peek() {
            while (Character.isWhitespace(current())) cursor++;
            return current();
        }
    }
}
