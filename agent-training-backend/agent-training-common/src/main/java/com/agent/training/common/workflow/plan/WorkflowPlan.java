package com.agent.training.common.workflow.plan;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.Set;

/** Java V1 的执行契约。只保留可执行的字段，画布坐标、编辑状态和凭据都不参与调用。 */
public record WorkflowPlan(List<Step> steps) {
    public static final String ENGINE_VERSION = "JAVA_DAG_V1";
    public static final int MAX_HISTORY_TURNS = 4;

    public WorkflowPlan { steps = List.copyOf(steps); }

    /** 控制边与变量读取分别建模。非相邻的数据依赖不参与分支激活。 */
    public record Inlet(String source, String port) {
        public boolean active(Map<String, JsonNode> values) {
            var from = values.get(source);
            return from != null && (port.equals("source") || port.equals(from.path("branch").asText()));
        }
    }

    public record Step(String id, String type, String title, List<String> dependencies,
                       List<Inlet> control, Set<String> reads, Operation operation) {
        public Step {
            dependencies = List.copyOf(dependencies);
            control = List.copyOf(control);
            reads = Set.copyOf(reads);
        }

        public boolean active(Map<String, JsonNode> inputs) {
            return control.isEmpty() || control.stream().anyMatch(edge -> edge.active(inputs));
        }
    }

    public sealed interface Operation permits Start, Template, Retrieval, Chat, End, Conditions.Choice, Merge,
            Agent, Http, StructuredModel, ListSelection, NumericExpression, SandboxCode, Document, Answer,
            ToolCatalog.Call, ContainerPlan.Block, ContainerPlan.Marker, ContainerPlan.Assign {}
    public record Merge(List<Reference> alternatives) implements Operation {
        public JsonNode select(Map<String, JsonNode> inputs) {
            for (var ref : alternatives) if (inputs.containsKey(ref.node())) return ref.read(inputs);
            throw new IllegalStateException("没有可用的分支结果");
        }
    }
    public record Start(List<Input> variables) implements Operation {}
    public record Template(Expression body) implements Operation {}
    public record Retrieval(UUID dataset, Reference query, int topK, String method, UUID reranker) implements Operation {}
    public static Map<String, Number> modelParameters(JsonNode params) { return NodeBindings.parameters(params); }

    public record Chat(String provider, String model, Map<String, Number> parameters, List<Prompt> prompts,
                       int historyTurns) implements Operation {}
    public record Prompt(String role, Expression body) {}
    public record Agent(Chat chat, List<String> tools, int maxSteps, int contextBytes) implements Operation {}
    public record Http(String endpoint, Map<String, Value> arguments) implements Operation {}
    public record Document(UUID dataset, UUID document) implements Operation {}
    public record Answer(Expression body) implements Operation {}
    public record End(Map<String, Reference> outputs) implements Operation {}

    public enum Kind {
        TEXT("string"), NUMBER("number"), BOOLEAN("boolean"), PASSAGES("array[object]"),
        TEXTS("array[string]"), NUMBERS("array[number]"), BOOLEANS("array[boolean]");

        private final String wire;
        Kind(String wire) { this.wire = wire; }
        public String wire() { return wire; }

        public Kind element() {
            return switch (this) {
                case TEXTS, PASSAGES -> TEXT;
                case NUMBERS -> NUMBER;
                case BOOLEANS -> BOOLEAN;
                default -> throw new IllegalArgumentException("迭代输入必须是数组");
            };
        }

        public Kind array() {
            return switch (this) {
                case TEXT -> TEXTS;
                case NUMBER -> NUMBERS;
                case BOOLEAN -> BOOLEANS;
                default -> throw new IllegalArgumentException("迭代输出只支持标量字段");
            };
        }
    }

    public record Reference(String node, String field, Kind kind) {
        public JsonNode read(Map<String, JsonNode> upstream) {
            var source = upstream.get(node);
            if (source == null || !source.hasNonNull(field)) throw new IllegalStateException("缺少上游变量");
            return source.get(field);
        }
    }

    public record Part(String literal, Reference reference) {}
    public record Expression(List<Part> parts) {
        /** 替换一次即结束。学员输入和知识片段即使含有模板标记也只会作为数据。 */
        public String render(Map<String, JsonNode> upstream) {
            var text = new StringBuilder();
            for (var part : parts) {
                var ref = part.reference();
                if (ref == null) text.append(part.literal());
                else if (ref.kind() == Kind.PASSAGES) {
                    var passages = ref.read(upstream);
                    for (int i = 0; i < passages.size(); i++) {
                        if (i > 0) text.append("\n\n");
                        text.append(passages.get(i).path("content").asText());
                        checkSize(text);
                    }
                } else if (ref.kind() == Kind.NUMBER) {
                    // JSONB 会重写数字的表示方式。恢复时不能把 1000 变成模型看到的 1E+3。
                    text.append(ref.read(upstream).decimalValue().stripTrailingZeros().toPlainString());
                } else if (ref.read(upstream).isArray()) text.append(ref.read(upstream));
                else text.append(ref.read(upstream).asText());
                checkSize(text);
            }
            return text.toString();
        }

        private static void checkSize(StringBuilder text) {
            if (text.length() > 64000) throw new IllegalArgumentException("节点展开后的文本过长");
        }
    }

    /** 常量与引用必须显式区分，模型输出等动态值绝不作为第二段 DSL 解析。 */
    public record Value(Reference ref, JsonNode literal) {
        public JsonNode read(Map<String, JsonNode> inputs) {
            return ref == null ? literal : ref.read(inputs);
        }
    }

    public record Input(String name, Kind kind, boolean required, int limit, List<String> choices,
                        JsonNode fallback, boolean attachment) {
        JsonNode bind(JsonNode supplied) {
            JsonNode value = supplied;
            if (empty(value) && fallback != null) value = fallback;
            if (empty(value)) {
                if (required || kind != Kind.TEXT) throw invalid();
                return JsonNodeFactory.instance.textNode("");
            }
            if (kind == Kind.TEXT && value.isTextual()) {
                String text = value.textValue();
                if (text.codePointCount(0, text.length()) <= limit && (choices.isEmpty() || choices.contains(text))) {
                    return value;
                }
            }
            if (kind == Kind.BOOLEAN && value.isBoolean()) return value;
            if (kind == Kind.NUMBER && (value.isNumber() || value.isTextual()) && value.asText().length() <= 64) {
                try {
                    BigDecimal number = new BigDecimal(value.asText());
                    if (number.precision() <= 32 && number.scale() >= -32 && number.scale() <= 32) {
                        return JsonNodeFactory.instance.numberNode(number.stripTrailingZeros());
                    }
                } catch (NumberFormatException ignored) {
                    // 输入统一使用可定位到字段名的错误，不回显学员数据。
                }
            }
            throw invalid();
        }

        private boolean empty(JsonNode value) {
            return value == null || value.isNull() || value.isTextual() && value.textValue().isBlank();
        }

        private IllegalArgumentException invalid() {
            return new IllegalArgumentException("请检查输入 " + name + " 的必填、类型、选项或长度限制");
        }
    }

    public ObjectNode bind(JsonNode inputs) {
        if (!inputs.isObject()) throw new IllegalArgumentException("工作流输入必须为对象");
        var result = JsonNodeFactory.instance.objectNode();
        for (var variable : ((Start) steps.get(0).operation()).variables()) {
            result.set(variable.name(), variable.bind(inputs.get(variable.name())));
        }
        inputs.fieldNames().forEachRemaining(name -> {
            if (!result.has(name)) throw new IllegalArgumentException("存在未声明的开始节点输入");
        });
        return result;
    }

    public static final int MAX_INSTANCES = 256;

    /** 预先计算最坏的实例数量。每一轮除子图外还有一个入口和一个收集屏障。 */
    static int instances(List<Step> steps) {
        int count = steps.size();
        for (var step : steps) {
            if (step.operation() instanceof Agent agent) count += 2 * agent.maxSteps();
            if (step.operation() instanceof ContainerPlan.Block block) count += block.limit() * (instances(block.steps()) + 2);
        }
        return count;
    }

    public List<Step> allSteps() {
        var result = new java.util.ArrayList<Step>();
        for (var step : steps) {
            result.add(step);
            if (step.operation() instanceof ContainerPlan.Block block) result.addAll(block.steps());
        }
        return List.copyOf(result);
    }

    public Set<String> outputNames() {
        var terminal = steps.get(steps.size() - 1).operation();
        return terminal instanceof Answer ? Set.of("answer") : Set.copyOf(((End) terminal).outputs().keySet());
    }

    public String endId() { return steps.get(steps.size() - 1).id(); }
}
