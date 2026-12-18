package com.agent.training.resource.nativeflow;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 校方模型的约束解码只接受固定类型。可执行性、输入输出、工具绑定和教学要求仍由 Task 独立校验。 */
final class PracticeOutputSchema {
    private PracticeOutputSchema() {}

    private static final Map<String, Object> TEXT = Map.of("type", "string", "minLength", 1);
    private static final Map<String, Object> BOOL = Map.of("type", "boolean");
    private static final Map<String, Object> COUNT = Map.of("type", "integer", "minimum", 1, "maximum", 8);
    private static final Map<String, Object> FIELDS = Map.of("type", "object", "additionalProperties", TEXT);

    static Map<String, Object> format(String profile) {
        if (profile.equals("repair_prompt")) {
            var repair = optional(object("analysis", TEXT), "workflow",
                    object("kind", options("llm", "knowledge", "dialogue"), "instruction", TEXT));
            return Map.of("type", "json_schema", "json_schema", Map.of("name", "repair_prompt", "schema", repair));
        }
        boolean scene = profile.startsWith("environment");
        var plan = object("name", TEXT, "description", TEXT, "inputFormat", TEXT, "outputFormat", TEXT,
                "workflow", workflow(profile), "cases", scene ? list(test(profile), 1, 1) : list(test(profile), 2, 12));
        optional(plan, "difficulty", options("简单", "中等", "困难"), "tags", list(TEXT, 1, 4),
                "hints", list(TEXT, 0, 3), "limits", limits());
        var unsupported = object("unsupported", Map.of("type", "boolean", "enum", List.of(true)));
        return Map.of("type", "json_schema", "json_schema", Map.of("name", "practice_" + profile,
                "schema", Map.of("type", "object", "anyOf", List.of(plan, unsupported))));
    }

    private static Map<String, Object> limits() {
        var limits = object();
        for (String key : List.of("maxSteps", "maxTools", "maxModels", "maxMillis", "maxTokens"))
            optional(limits, key, Map.of("type", "integer", "minimum", 0));
        return limits;
    }

    private static Map<String, Object> workflow(String profile) {
        return switch (profile) {
            case "json", "llm", "semantic", "words" -> object("kind", options("llm"), "instruction", TEXT);
            case "knowledge", "citation" -> object("kind", options("knowledge"), "instruction", TEXT);
            case "dialogue" -> object("kind", options("dialogue"), "instruction", TEXT);
            case "extract" -> object("kind", options("extract"), "fields", list(TEXT, 1, 8),
                    "separator", TEXT, "instruction", TEXT);
            case "team" -> object("kind", options("team"), "first", TEXT, "second", TEXT);
            case "template" -> object("kind", options("template"), "template", TEXT);
            case "branch", "branch_lines" -> object("kind", options("branch"), "branches",
                    list(object("keywords", list(TEXT, 1, 8), "answer", TEXT), 1, 5), "fallback", TEXT);
            case "iteration" -> object("kind", options("iteration"), "limit", COUNT, "instruction", TEXT);
            case "loop" -> optional(object("kind", options("loop"), "limit", COUNT), "instruction", TEXT);
            case "live" -> object("kind", options("live"), "source", options("paper", "sun", "geo"));
            case "environment_room" -> object("kind", options("tool"), "tool", options("room.book"));
            case "environment_order" -> object("kind", options("tool"), "tool", options("order.cancel"));
            case "environment_lookup" -> object("kind", options("tool"), "tool", options("data.lookup"));
            case "environment_stock" -> Map.of("anyOf", List.of(
                    object("kind", options("tool"), "tool", options("library.stock")),
                    object("kind", options("agent"), "instruction", TEXT, "tools", list(options("library.stock"), 1, 1))));
            case "environment_travel" -> object("kind", options("agent"), "instruction", TEXT,
                    "tools", list(options("travel.weather", "travel.hours"), 2, 2));
            case "environment" -> Map.of("anyOf", List.of(
                    object("kind", options("tool"), "tool", options("library.stock", "room.book", "order.cancel", "data.lookup")),
                    object("kind", options("agent"), "tools", list(options("travel.weather", "travel.hours", "library.stock"), 1, 3),
                            "instruction", TEXT)));
            case "pipeline" -> object("kind", options("pipeline"), "inputs", list(TEXT, 1, 8),
                    "steps", list(optional(object("kind", options("tool", "template", "llm"), "as", TEXT,
                            "from", list(TEXT, 1, 8)), "tool", TEXT, "template", TEXT, "instruction", TEXT), 1, 6),
                    "outputs", FIELDS);
            default -> throw new IllegalArgumentException("未知的出题协议");
        };
    }

    private static Map<String, Object> test(String profile) {
        if (profile.startsWith("environment_")) {
            // 只接受当前环境的列，避免模型把地点写入订单、把库存格式写入预约记录。
            String kind = profile.substring("environment_".length());
            var row = switch (kind) {
                case "order" -> object("key", TEXT, "value", options("待发货", "已发货", "已取消"));
                case "room" -> object("key", TEXT, "value", options("空闲", "已预约"));
                case "stock" -> object("key", TEXT, "value", TEXT, "place", TEXT);
                case "travel" -> object("key", TEXT, "value", TEXT, "place", TEXT, "time", TEXT);
                case "lookup" -> object("key", TEXT, "value", TEXT);
                default -> throw new IllegalArgumentException("未知的模拟环境");
            };
            var scene = object("kind", options(kind), "target", TEXT, "rows", list(row, 1, 24), "evidence", BOOL);
            if ("stock".equals(kind)) optional(scene, "format", options("count"));
            var enabled = Map.of("type", "boolean", "enum", List.of(true));
            return object("name", TEXT, "input", TEXT, "public", enabled, "mode", options("environment"),
                    "variants", enabled, "scenario", scene);
        }
        if (profile.equals("environment")) {
            var row = optional(object("key", TEXT, "value", TEXT), "place", TEXT, "time", TEXT);
            var scene = optional(object("kind", options("stock", "lookup", "room", "order", "travel"),
                    "target", TEXT, "rows", list(row, 1, 24), "evidence", BOOL), "format", options("count"));
            return object("name", TEXT, "input", TEXT, "public", BOOL, "mode", options("environment"),
                    "variants", BOOL, "scenario", scene);
        }
        if (profile.equals("live")) return object("name", TEXT, "input", TEXT, "public", BOOL, "mode", options("live"),
                "tool", options("paper.title", "sun.rise", "sun.set", "geo.locate", "geo.weather"));
        if (profile.equals("pipeline")) return object("name", TEXT, "inputs", FIELDS, "public", BOOL,
                "mode", options("outputs"), "expected", FIELDS);
        var mode = switch (profile) {
            case "semantic", "words", "json", "citation" -> profile;
            case "iteration" -> "json";
            default -> "text";
        };
        Object expected = switch (profile) {
            case "iteration" -> list(TEXT, 1, 8);
            case "json" -> Map.of("anyOf", List.of(Map.of("type", "object"), Map.of("type", "array")));
            default -> TEXT;
        };
        var input = "branch_lines".equals(profile) ? list(TEXT, 2, 20) : TEXT;
        var item = object("name", TEXT, "input", input, "public", BOOL, "mode", options(mode), "expected", expected);
        switch (profile) {
            case "semantic" -> required(item, "criterion", TEXT);
            case "words" -> {
                required(item, "include", list(TEXT, 1, 12));
                optional(item, "exclude", list(TEXT, 0, 12));
            }
            case "dialogue" -> required(item, "dialogue",
                    list(object("question", TEXT), 1, 4));
            case "citation" -> required(item, "citation", TEXT, "reference", TEXT);
            case "branch", "branch_lines" -> optional(item, "action", options("if-else"));
            case "iteration", "loop" -> optional(item, "action", options(profile));
            default -> { }
        }
        return item;
    }

    private static Map<String, Object> list(Object items, int min, int max) {
        return Map.of("type", "array", "items", items, "minItems", min, "maxItems", max);
    }

    private static Map<String, Object> options(String... choices) {
        return Map.of("type", "string", "enum", List.of(choices));
    }

    // 属性使用固定顺序，先生成输入再生成答案。可选键不应被写成 null。
    private static Map<String, Object> object(Object... fields) {
        var schema = new LinkedHashMap<String, Object>();
        schema.put("type", "object");
        schema.put("properties", new LinkedHashMap<String, Object>());
        schema.put("additionalProperties", false);
        required(schema, fields);
        return schema;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> optional(Map<String, Object> schema, Object... fields) {
        var properties = (Map<String, Object>) schema.get("properties");
        for (int i = 0; i < fields.length; i += 2) properties.put((String) fields[i], fields[i + 1]);
        return schema;
    }

    private static void required(Map<String, Object> schema, Object... fields) {
        optional(schema, fields);
        schema.put("required", List.copyOf(((Map<?, ?>) schema.get("properties")).keySet()));
    }
}
