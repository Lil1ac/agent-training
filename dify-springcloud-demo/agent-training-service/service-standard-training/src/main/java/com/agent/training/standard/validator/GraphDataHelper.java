package com.agent.training.standard.validator;

import java.util.*;

public class GraphDataHelper {
    private GraphDataHelper() {
    }

    public static List<Map<String, Object>> getNodes(Map<String, Object> graphData) {
        if (graphData == null) return Collections.emptyList();
        Object nodes = graphData.get("nodes");
        if (!(nodes instanceof List<?> list)) return Collections.emptyList();
        List<Map<String, Object>> result = new ArrayList<>();
        for (Object o : list) {
            if (o instanceof Map<?, ?> m) {
                result.add((Map<String, Object>) m);
            }
        }
        return result;
    }

    public static List<Map<String, Object>> getEdges(Map<String, Object> graphData) {
        if (graphData == null) return Collections.emptyList();
        Object edges = graphData.get("edges");
        if (!(edges instanceof List<?> list)) return Collections.emptyList();
        List<Map<String, Object>> result = new ArrayList<>();
        for (Object o : list) {
            if (o instanceof Map<?, ?> m) {
                result.add((Map<String, Object>) m);
            }
        }
        return result;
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

    /** 是否为 Dify agent 节点（以 data.type == "agent" 为准，与顶层 type 无关） */
    public static boolean isAgentNode(Map<String, Object> node) {
        return "agent".equalsIgnoreCase(getNodeType(node));
    }

    /** 从节点 data 中取 agent 策略提供方名称，非 agent 节点返回 null */
    public static String getAgentStrategyProviderName(Map<String, Object> node) {
        Map<String, Object> data = getNodeData(node);
        if (data == null || !"agent".equalsIgnoreCase(String.valueOf(data.get("type")))) return null;
        Object v = data.get("agent_strategy_provider_name");
        return v != null ? String.valueOf(v) : null;
    }

    /** 从节点 data 中取 agent 策略名称，非 agent 节点返回 null */
    public static String getAgentStrategyName(Map<String, Object> node) {
        Map<String, Object> data = getNodeData(node);
        if (data == null || !"agent".equalsIgnoreCase(String.valueOf(data.get("type")))) return null;
        Object v = data.get("agent_strategy_name");
        return v != null ? String.valueOf(v) : null;
    }

    /** 从节点 data 中取 agent_parameters（Map），非 agent 节点或未配置时返回空 Map */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> getAgentParameters(Map<String, Object> node) {
        Map<String, Object> data = getNodeData(node);
        if (data == null || !"agent".equalsIgnoreCase(String.valueOf(data.get("type")))) return Collections.emptyMap();
        Object v = data.get("agent_parameters");
        if (v instanceof Map<?, ?> m) return (Map<String, Object>) m;
        return Collections.emptyMap();
    }

    /**
     * 取节点展示名（用于校验提示）：优先 data.title / data.label，否则类型，再否则 id。
     */
    public static String getNodeDisplayName(Map<String, Object> node) {
        if (node == null) return null;
        Map<String, Object> data = getNodeData(node);
        Object title = data != null ? data.get("title") : null;
        if (title != null && !String.valueOf(title).isBlank()) return String.valueOf(title).trim();
        Object label = data != null ? data.get("label") : null;
        if (label != null && !String.valueOf(label).isBlank()) return String.valueOf(label).trim();
        String type = getNodeType(node);
        if (type != null && !type.isBlank()) return type;
        return getNodeId(node);
    }

    public static Map<String, Map<String, Object>> indexNodesById(Map<String, Object> graphData) {
        Map<String, Map<String, Object>> index = new HashMap<>();
        for (Map<String, Object> n : getNodes(graphData)) {
            String id = getNodeId(n);
            if (id != null) index.put(id, n);
        }
        return index;
    }

    private static final List<String> PROMPT_TEMPLATE_ROLES = List.of("system", "user", "assistant");

    /**
     * 从 prompt_template 列表中取首个指定 role 的消息的 text；无则返回 null。
     */
    public static String getPromptTemplateTextByRole(List<?> promptTemplate, String role) {
        if (promptTemplate == null || role == null || role.isBlank()) return null;
        for (Object item : promptTemplate) {
            if (!(item instanceof Map<?, ?> m)) continue;
            Object r = ((Map<?, ?>) item).get("role");
            if (role.equals(r != null ? String.valueOf(r) : null)) {
                Object text = ((Map<?, ?>) item).get("text");
                return text != null ? String.valueOf(text) : null;
            }
        }
        return null;
    }

    public static Object deepGet(Map<String, Object> root, String path) {
        if (root == null || path == null || path.isBlank()) return null;
        String normalized = path.startsWith("data.") ? path.substring(5) : path;
        String[] parts = normalized.split("\\.");
        if (parts.length >= 2 && "prompt_template".equals(parts[0]) && PROMPT_TEMPLATE_ROLES.contains(parts[1])) {
            Object pt = root.get(parts[0]);
            if (pt instanceof List<?> list) return getPromptTemplateTextByRole(list, parts[1]);
        }
        Object current = root;
        for (String p : parts) {
            if (!(current instanceof Map<?, ?> m)) return null;
            current = m.get(p);
        }
        return current;
    }
}

