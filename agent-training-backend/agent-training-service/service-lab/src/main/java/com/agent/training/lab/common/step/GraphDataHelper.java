package com.agent.training.lab.common.step;

import java.util.*;

/**
 * 图数据与节点 data 的只读访问。协议固定：节点在 graphData.nodes，字段为 snake_case（如 prompt_template、role、text）。
 */
public final class GraphDataHelper {

    private static final List<String> PROMPT_ROLES = List.of("system", "user", "assistant");

    private GraphDataHelper() {}

    // ---------- 图与节点 ----------

    public static List<Map<String, Object>> getNodes(Map<String, Object> graphData) {
        Object nodes = graphPayload(graphData).get("nodes");
        if (!(nodes instanceof List<?> list)) return Collections.emptyList();
        List<Map<String, Object>> result = new ArrayList<>();
        for (Object o : list) {
            if (o instanceof Map<?, ?> m) result.add((Map<String, Object>) m);
        }
        return result;
    }

    public static List<Map<String, Object>> getEdges(Map<String, Object> graphData) {
        Object edges = graphPayload(graphData).get("edges");
        if (!(edges instanceof List<?> list)) return Collections.emptyList();
        List<Map<String, Object>> result = new ArrayList<>();
        for (Object o : list) {
            if (o instanceof Map<?, ?> m) result.add((Map<String, Object>) m);
        }
        return result;
    }

    /** 导入和保存可能保留 DSL 外层，步骤规则只读取图本身。 */
    private static Map<?, ?> graphPayload(Map<String, Object> graphData) {
        if (graphData == null) return Collections.emptyMap();
        if (graphData.get("graph") instanceof Map<?, ?> graph) return graph;
        if (graphData.get("workflow") instanceof Map<?, ?> workflow
                && workflow.get("graph") instanceof Map<?, ?> graph) return graph;
        return graphData;
    }

    public static String getNodeId(Map<String, Object> node) {
        if (node == null) return null;
        Object id = node.get("id");
        return id != null ? String.valueOf(id) : null;
    }

    public static Map<String, Object> getNodeData(Map<String, Object> node) {
        if (node == null) return Collections.emptyMap();
        Object data = node.get("data");
        if (!(data instanceof Map<?, ?> m)) return Collections.emptyMap();
        return (Map<String, Object>) m;
    }

    public static String getNodeType(Map<String, Object> node) {
        Map<String, Object> data = getNodeData(node);
        Object type = data.get("type");
        return type != null ? String.valueOf(type) : null;
    }

    public static String getNodeDisplayName(Map<String, Object> node) {
        if (node == null) return null;
        Map<String, Object> data = getNodeData(node);
        Object title = data != null ? data.get("title") : null;
        if (title != null && !String.valueOf(title).isBlank()) return String.valueOf(title).trim();
        Object label = data != null ? data.get("label") : null;
        if (label != null && !String.valueOf(label).isBlank()) return String.valueOf(label).trim();
        String type = getNodeType(node);
        if (type != null && !type.isBlank()) return type;
        return "该节点";
    }

    public static Map<String, Map<String, Object>> indexNodesById(Map<String, Object> graphData) {
        Map<String, Map<String, Object>> index = new HashMap<>();
        for (Map<String, Object> n : getNodes(graphData)) {
            String id = getNodeId(n);
            if (id != null) index.put(id, n);
        }
        return index;
    }

    public static Map<String, Object> getNodeById(Map<String, Object> graphData, String nodeId) {
        if (nodeId == null || nodeId.isBlank()) return null;
        Map<String, Map<String, Object>> index = indexNodesById(graphData);
        Map<String, Object> node = index.get(nodeId);
        if (node != null) return node;
        return index.get(String.valueOf(nodeId));
    }

    // ---------- 字段取值（Dify 包装、prompt_template 整块/分角色） ----------

    /** 解包 Dify 的 { type: "constant"|"variable", value } 为 value。 */
    public static Object unwrapDifyFieldValue(Object value) {
        if (value == null) return null;
        if (!(value instanceof Map<?, ?> m)) return value;
        Object type = ((Map<String, Object>) m).get("type");
        Object val = ((Map<String, Object>) m).get("value");
        if ("constant".equals(type) || "variable".equals(type)) return val;
        return value;
    }

    /**
     * 根据 fieldPath 从节点 data 取值。
     * data.prompt_template → 解包后的 List；data.prompt_template.system/user/assistant → 该 role 的 text 字符串；其他 → deepGet 后解包。
     */
    public static Object getFieldValueFromNodeData(Map<String, Object> data, String fieldPath) {
        if (data == null || fieldPath == null || fieldPath.isBlank()) return null;
        String path = fieldPath.startsWith("data.") ? fieldPath.substring(5) : fieldPath;
        String[] parts = path.split("\\.");
        if ("prompt_template".equals(parts[0])) {
            Object listRaw = data.get("prompt_template");
            Object list = unwrapDifyFieldValue(listRaw);
            if (parts.length == 1) return list;
            if (parts.length >= 2 && PROMPT_ROLES.contains(parts[1]))
                return list instanceof List<?> ? getPromptTextByRole((List<?>) list, parts[1]) : null;
        }
        return unwrapDifyFieldValue(deepGet(data, path));
    }

    private static Object deepGet(Map<String, Object> root, String path) {
        if (root == null || path == null || path.isBlank()) return null;
        String[] parts = path.split("\\.");
        Object current = root;
        for (String p : parts) {
            if (!(current instanceof Map<?, ?> m)) return null;
            current = ((Map<String, Object>) m).get(p);
        }
        return current;
    }

    private static String getPromptTextByRole(List<?> list, String role) {
        if (list == null || role == null || role.isBlank()) return null;
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> map)) continue;
            if (!role.equals(String.valueOf(map.get("role")).trim())) continue;
            Object text = unwrapDifyFieldValue(map.get("text"));
            return text != null ? String.valueOf(text).trim() : null;
        }
        return null;
    }

    // ---------- Prompt 列表：比较与是否已配置 ----------

    /** 协议固定：消息为 { id, role, text }，比较时只认 role + text，忽略 id。 */
    public static boolean promptTemplateListEquals(Object actual, Object expected) {
        Object a = unwrapDifyFieldValue(actual);
        Object b = unwrapDifyFieldValue(expected);
        if (!(a instanceof List<?> la) || !(b instanceof List<?> lb) || la.size() != lb.size()) return false;
        for (int i = 0; i < la.size(); i++) {
            PromptMessage ma = toPromptMessage(la.get(i));
            PromptMessage mb = toPromptMessage(lb.get(i));
            if (ma == null || mb == null || !ma.equals(mb)) return false;
        }
        return true;
    }

    /** 整块 prompt 是否已配置：非空列表且至少一条消息的 text 非空。 */
    public static boolean isPromptTemplateListConfigured(Object value) {
        value = unwrapDifyFieldValue(value);
        if (!(value instanceof List<?> list) || list.isEmpty()) return false;
        for (Object item : list) {
            item = unwrapDifyFieldValue(item);
            PromptMessage msg = toPromptMessage(item);
            if (msg != null && msg.text() != null && !msg.text().isBlank()) return true;
        }
        return false;
    }

    /** 协议固定：每条消息为 Map，含 role、text。 */
    private static PromptMessage toPromptMessage(Object item) {
        if (!(item instanceof Map<?, ?> map)) return null;
        String role = map.get("role") != null ? String.valueOf(map.get("role")).trim().toLowerCase() : "";
        Object text = unwrapDifyFieldValue(map.get("text"));
        String s = text != null ? String.valueOf(text).trim() : "";
        return new PromptMessage(role, s);
    }

    private record PromptMessage(String role, String text) {}
}
