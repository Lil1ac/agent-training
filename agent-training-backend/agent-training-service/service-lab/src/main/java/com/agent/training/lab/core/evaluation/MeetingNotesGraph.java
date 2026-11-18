package com.agent.training.lab.core.evaluation;

import com.agent.training.lab.common.step.GraphDataHelper;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** 正式用例只执行这道题的三个节点。重建提交图的运行字段，避免透传附加节点、工具或环境变量。 */
final class MeetingNotesGraph {
    private static final List<String> NODE_TYPES = List.of("start", "template-transform", "end");
    private static final Set<String> INPUTS = Set.of("topic", "decisions", "actions");
    private static final Pattern INTERPOLATION = Pattern.compile("\\{\\{\\s*(?:topic|decisions|actions)\\s*}}");

    private MeetingNotesGraph() {}

    static Map<String, Object> forEvaluation(Map<String, Object> graph) {
        if (graph == null) throw invalid();
        var sourceNodes = GraphDataHelper.getNodes(graph);
        var sourceEdges = GraphDataHelper.getEdges(graph);
        if (sourceNodes.size() != NODE_TYPES.size() || sourceEdges.size() != NODE_TYPES.size() - 1) throw invalid();

        Map<String, String> ids = new HashMap<>();
        Set<String> distinctIds = new HashSet<>();
        Map<String, Map<String, Object>> data = new HashMap<>();
        for (var node : sourceNodes) {
            String type = GraphDataHelper.getNodeType(node);
            String id = GraphDataHelper.getNodeId(node);
            if (!(node.get("id") instanceof String) || id.isBlank() || id.length() > 128
                    || type == null || !NODE_TYPES.contains(type) || ids.putIfAbsent(type, id) != null
                    || !distinctIds.add(id)) throw invalid();
            data.put(type, GraphDataHelper.getNodeData(node));
        }

        String start = ids.get("start");
        String format = ids.get("template-transform");
        String end = ids.get("end");
        var expectedEdges = Set.of(List.of(start, format), List.of(format, end));
        var actualEdges = new HashSet<List<Object>>();
        for (var edge : sourceEdges) {
            if (!(edge.get("source") instanceof String source) || !(edge.get("target") instanceof String target)
                    || !actualEdges.add(List.of(source, target))) throw invalid();
        }
        if (!actualEdges.equals(expectedEdges)) throw invalid();

        var startVariables = checkedStart(data.get("start").get("variables"));
        var template = data.get("template-transform").get("template");
        if (!(template instanceof String sourceTemplate) || sourceTemplate.length() > 10000
                || !supportedTemplate(sourceTemplate)) throw invalid();
        var bindings = checkedBindings(data.get("template-transform").get("variables"), start);
        var endOutputs = fields(data.get("end").get("outputs"));
        if (endOutputs.size() != 1 || !"minutes".equals(endOutputs.get(0).get("variable"))
                || !List.of(format, "output").equals(endOutputs.get(0).get("value_selector"))) throw invalid();

        return Map.of("nodes", List.of(
                node(start, "start", "会议素材", Map.of("variables", startVariables)),
                node(format, "template-transform", "排版纪要", Map.of("template", sourceTemplate, "variables", bindings)),
                node(end, "end", "输出纪要", Map.of("outputs", List.of(
                        Map.of("variable", "minutes", "value_selector", List.of(format, "output"), "value_type", "string"))))),
                "edges", List.of(edge(start, format, "start", "template-transform"),
                        edge(format, end, "template-transform", "end")));
    }

    private static boolean supportedTemplate(String template) {
        String literal = INTERPOLATION.matcher(template).replaceAll("");
        // 输入作为 Jinja 变量传入。教学题仅要求插值，任意表达式与控制语句不进入后台执行。
        return List.of("{{", "}}", "{%", "%}", "{#", "#}").stream().noneMatch(literal::contains);
    }

    private static List<Map<String, Object>> checkedStart(Object value) {
        Set<String> names = new HashSet<>();
        var variables = fields(value);
        if (variables.size() != INPUTS.size()) throw invalid();
        return variables.stream().map(field -> {
            var name = field.get("variable");
            var type = field.get("type");
            if (!(name instanceof String variable) || !INPUTS.contains(variable) || !names.add(variable)
                    || !("text-input".equals(type) || "paragraph".equals(type))) throw invalid();
            int maximum = "topic".equals(variable) ? 120 : 2000;
            return Map.of("variable", (Object) variable, "label", variable, "type", type,
                    "required", true, "max_length", maximum, "options", List.of());
        }).toList();
    }

    private static List<Map<String, Object>> checkedBindings(Object value, String start) {
        Set<String> names = new HashSet<>();
        var variables = fields(value);
        if (variables.size() != INPUTS.size()) throw invalid();
        return variables.stream().map(field -> {
            var name = field.get("variable");
            if (!(name instanceof String variable) || !INPUTS.contains(variable) || !names.add(variable)
                    || !List.of(start, variable).equals(field.get("value_selector"))) throw invalid();
            return Map.of("variable", (Object) variable, "value_selector", List.of(start, variable), "value_type", "string");
        }).toList();
    }

    private static List<Map<?, ?>> fields(Object value) {
        if (!(value instanceof List<?> fields) || fields.stream().anyMatch(field -> !(field instanceof Map<?, ?>))) {
            throw invalid();
        }
        return fields.stream().<Map<?, ?>>map(field -> (Map<?, ?>) field).toList();
    }

    private static Map<String, Object> node(String id, String type, String title, Map<String, Object> fields) {
        var data = new HashMap<>(fields);
        data.put("type", type);
        data.put("title", title);
        return Map.of("id", id, "type", "custom", "data", data);
    }

    private static Map<String, Object> edge(String source, String target, String sourceType, String targetType) {
        return Map.of("id", source + "-source-" + target + "-target", "type", "custom",
                "source", source, "target", target, "sourceHandle", "source", "targetHandle", "target",
                "data", Map.of("sourceType", sourceType, "targetType", targetType,
                        "isInLoop", false, "isInIteration", false));
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("请使用开始、模板转换和结束节点，按题目要求连接变量，并使用 Markdown 文本和简单变量插值");
    }
}
