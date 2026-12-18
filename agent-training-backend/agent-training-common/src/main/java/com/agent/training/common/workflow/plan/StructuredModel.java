package com.agent.training.common.workflow.plan;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.agent.training.common.workflow.plan.WorkflowCompiler.require;
import static com.agent.training.common.workflow.plan.WorkflowPlan.*;

/** 编译时固定允许的分类和提取字段，模型结果只能填值，不能新增端口或改变图。 */
public record StructuredModel(Chat chat, Map<String, String> classes, Map<String, Kind> fields)
        implements Operation {

    static StructuredModel compile(boolean classify, JsonNode data, NodeBindings bindings) {
        var classes = new LinkedHashMap<String, String>();
        var fields = new LinkedHashMap<String, Kind>();
        var json = JsonNodeFactory.instance;
        String instruction;
        if (classify) {
            // 从编译时的白名单生成完整候选，弱模型无需从标签猜测或构造端口 ID。
            var choices = new StringBuilder("请把输入分到一个类别。对每个类别按含义判断，只返回一个完整的 JSON，不得添加其他内容。");
            for (var option : NodeBindings.list(data, "classes", 8, false)) {
                var id = NodeBindings.text(option.path("id"), 64, false);
                var label = NodeBindings.text(option.path("name"), 128, false).trim();
                require(id.matches("[A-Za-z0-9_-]+") && !Set.of("source", "constructor", "__proto__", "prototype").contains(id)
                        && !classes.containsValue(label) && classes.putIfAbsent(id, label) == null,
                        "请检查分类标识和名称，不得重复");
                choices.append("\n如果属于").append(json.textNode(label))
                        .append("，只输出 ").append(json.objectNode().put("class_id", id));
            }
            require(classes.size() >= 2, "请至少设置两个分类");
            bindings.declare("class_id", Kind.TEXT);
            bindings.declare("class_name", Kind.TEXT);
            instruction = choices.toString();
        } else {
            var schema = json.objectNode();
            for (var parameter : NodeBindings.list(data, "parameters", 12, false)) {
                var name = NodeBindings.fieldName(parameter.path("name"));
                var kind = switch (parameter.path("type").asText()) {
                    case "string" -> Kind.TEXT;
                    case "number" -> Kind.NUMBER;
                    case "boolean" -> Kind.BOOLEAN;
                    default -> throw new IllegalArgumentException("提取字段只支持文本、数字和布尔");
                };
                require(!Set.of("usage", "branch").contains(name) && fields.putIfAbsent(name, kind) == null
                                && (!parameter.has("required") || parameter.path("required").isBoolean()
                                && parameter.path("required").booleanValue()),
                        "提取字段必须全部必填，不能重名或使用保留字段");
                bindings.declare(name, kind);
                var entry = schema.putObject(name).put("type", kind.wire());
                if (parameter.has("description")) entry.put("description",
                        NodeBindings.text(parameter.path("description"), 256, true));
            }
            instruction = "你是信息抽取器。直接复制原文中的值，不要推理或计算。只输出一行 JSON，不使用 Markdown 或代码块。"
                    + "严格按下列字段输出，不增删键，缺失值为 null。\n字段 " + schema;
        }
        var guidance = data.has("instruction") ? NodeBindings.text(data.path("instruction"), 2000, true) : "";
        var query = bindings.inline(data.path("query"));
        var system = new Expression(List.of(new Part(guidance.isBlank() ? instruction : instruction + "\n" + guidance, null)));
        var chat = bindings.model(data.path("model"), List.of(new Prompt("system", system), new Prompt("user", query)));
        return new StructuredModel(chat, Map.copyOf(classes), Map.copyOf(fields));
    }

    /** 只接受完整且符合声明的响应。错误值不能悄悄转为 0、false 或任意兜底分支。 */
    public ObjectNode validate(JsonNode raw) {
        require(raw != null && raw.isObject(), "模型结果必须是一个对象");
        var out = JsonNodeFactory.instance.objectNode();
        if (!classes.isEmpty()) {
            var value = raw.path("class_id");
            require(raw.size() == 1 && value.isTextual() && classes.containsKey(value.textValue()),
                    "模型未返回可用分类");
            String id = value.textValue();
            return out.put("branch", id).put("class_id", id).put("class_name", classes.get(id));
        }
        require(raw.size() == fields.size(), "提取字段数量不符");
        fields.forEach((name, kind) -> {
            var value = raw.path(name);
            boolean valid = switch (kind) {
                case TEXT -> value.isTextual() && value.textValue().length() <= 4000;
                case NUMBER -> value.isNumber() && Double.isFinite(value.doubleValue())
                        && value.decimalValue().precision() <= 32
                        && value.decimalValue().scale() >= -32 && value.decimalValue().scale() <= 32;
                case BOOLEAN -> value.isBoolean();
                default -> false;
            };
            require(valid, "模型提取结果缺失或类型不符");
            out.set(name, value);
        });
        return out;
    }
}
