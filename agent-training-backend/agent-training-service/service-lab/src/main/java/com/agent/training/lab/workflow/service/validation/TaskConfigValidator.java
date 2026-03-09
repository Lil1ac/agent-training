package com.agent.training.lab.workflow.service.validation;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.task.dto.GraphConfigDTO;
import com.agent.training.task.dto.TaskDTO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Slf4j
@Component
public class TaskConfigValidator {

    private static final Set<String> IMPLICIT_ALLOWED_NODE_TYPES = Set.of("start", "end");
    private static final String NODE_TYPE_ANSWER = "answer";
    private static final String APP_MODE_CHATFLOW = "advanced-chat";
    /** 节点名称字段路径，始终允许学生修改，不参与锁定 */
    private static final String NODE_TITLE_PATH = "data.title";

    public void validate(TaskDTO task, Map<String, Object> studentGraphWrapper) {
        if (task == null) {
            throw new BusinessException("task_not_found", "任务不存在，无法校验");
        }
        Map<String, Object> studentGraph = extractGraph(studentGraphWrapper);
        Map<String, Object> templateGraph = extractGraph(task.getTemplateGraph());
        validateAnswerNodeOnlyForChatflow(task, studentGraph);
        validateAllowedNodes(null, studentGraph);
        validateGlobalConfig(null, studentGraph, templateGraph);
        validateNodeRules(null, studentGraph, templateGraph);
    }

    /** 直接回复（answer）节点仅允许在聊天工作流（advanced-chat）中使用 */
    private void validateAnswerNodeOnlyForChatflow(TaskDTO task, Map<String, Object> studentGraph) {
        boolean isChatflow = APP_MODE_CHATFLOW.equals(task.getDifyAppMode());
        for (Map<String, Object> node : getNodes(studentGraph)) {
            String nodeType = getNodeType(node);
            if (NODE_TYPE_ANSWER.equals(nodeType) && !isChatflow) {
                throw new BusinessException("task_config_violation", "直接回复（answer）节点仅适用于聊天工作流（advanced-chat）");
            }
        }
    }

    private void validateAllowedNodes(List<String> allowedNodes, Map<String, Object> studentGraph) {
        if (allowedNodes == null || allowedNodes.isEmpty()) {
            return;
        }
        Set<String> allowed = new HashSet<>();
        for (String nodeType : allowedNodes) {
            if (nodeType != null) {
                allowed.add(nodeType.trim().toLowerCase());
            }
        }
        allowed.addAll(IMPLICIT_ALLOWED_NODE_TYPES);

        for (Map<String, Object> node : getNodes(studentGraph)) {
            String nodeType = getNodeType(node);
            if (nodeType == null) {
                continue;
            }
            if (!allowed.contains(nodeType.toLowerCase())) {
                throw new BusinessException("task_config_violation", "节点类型不允许: " + nodeType);
            }
        }
    }

    private void validateGlobalConfig(GraphConfigDTO graphConfig, Map<String, Object> studentGraph, Map<String, Object> templateGraph) {
        if (graphConfig == null || graphConfig.getGlobal() == null) {
            return;
        }
        GraphConfigDTO.GlobalConfig global = graphConfig.getGlobal();

        if (Boolean.FALSE.equals(global.getAllowAddNode()) && !templateGraph.isEmpty()) {
            Set<String> templateNodeIds = getNodeIds(templateGraph);
            for (Map<String, Object> node : getNodes(studentGraph)) {
                String nodeId = String.valueOf(node.get("id"));
                if (!templateNodeIds.contains(nodeId)) {
                    throw new BusinessException("task_config_violation", "不允许新增节点: " + nodeId);
                }
            }
        }

        if (Boolean.FALSE.equals(global.getAllowDeleteNode()) && !templateGraph.isEmpty()) {
            Set<String> studentNodeIds = getNodeIds(studentGraph);
            for (String templateNodeId : getNodeIds(templateGraph)) {
                if (!studentNodeIds.contains(templateNodeId)) {
                    throw new BusinessException("task_config_violation", "不允许删除节点: " + templateNodeId);
                }
            }
        }

        if (Boolean.FALSE.equals(global.getAllowChangeEdge()) && !templateGraph.isEmpty()) {
            Set<String> templateEdges = getEdgeSignatures(templateGraph);
            Set<String> studentEdges = getEdgeSignatures(studentGraph);
            if (!templateEdges.equals(studentEdges)) {
                throw new BusinessException("task_config_violation", "不允许修改连线");
            }
        }
    }

    private void validateNodeRules(GraphConfigDTO graphConfig, Map<String, Object> studentGraph, Map<String, Object> templateGraph) {
        if (graphConfig == null || templateGraph.isEmpty()) {
            return;
        }

        Map<String, Map<String, Object>> templateNodeMap = indexNodesById(templateGraph);
        for (Map<String, Object> studentNode : getNodes(studentGraph)) {
            String nodeId = String.valueOf(studentNode.get("id"));
            String nodeType = getNodeType(studentNode);

            GraphConfigDTO.NodeConfig rule = resolveRule(graphConfig, nodeId, nodeType);
            if (rule == null) {
                continue;
            }

            Map<String, Object> templateNode = templateNodeMap.get(nodeId);
            if (templateNode == null) {
                continue;
            }

            if (Boolean.TRUE.equals(rule.getLockPosition())) {
                validateLockedPosition(nodeId, studentNode, templateNode);
            }

            if (rule.getEditableFields() != null) {
                validateEditableFields(nodeId, studentNode, templateNode, rule.getEditableFields());
            }
        }

        if (graphConfig.getNodes() != null) {
            for (Map.Entry<String, GraphConfigDTO.NodeConfig> entry : graphConfig.getNodes().entrySet()) {
                if (entry.getValue() == null) continue;
                if (Boolean.FALSE.equals(entry.getValue().getAllowDelete())) {
                    String protectedId = entry.getKey();
                    if (!getNodeIds(studentGraph).contains(protectedId)) {
                        throw new BusinessException("task_config_violation", "不允许删除指定节点: " + protectedId);
                    }
                }
            }
        }
    }

    private void validateLockedPosition(String nodeId,
                                        Map<String, Object> studentNode,
                                        Map<String, Object> templateNode) {
        Map<String, Object> studentPos = safeMap(studentNode.get("position"));
        Map<String, Object> templatePos = safeMap(templateNode.get("position"));
        if (!Objects.equals(studentPos, templatePos)) {
            throw new BusinessException("task_config_violation", "锁定节点不允许移动: " + nodeId);
        }
    }

    private void validateEditableFields(String nodeId,
                                        Map<String, Object> studentNode,
                                        Map<String, Object> templateNode,
                                        List<String> editableFields) {
        Map<String, Object> studentData = safeMap(studentNode.get("data"));
        Map<String, Object> templateData = safeMap(templateNode.get("data"));

        Map<String, Object> studentLeaf = new HashMap<>();
        Map<String, Object> templateLeaf = new HashMap<>();
        collectLeafValues(studentData, "data", studentLeaf);
        collectLeafValues(templateData, "data", templateLeaf);

        Set<String> allPaths = new HashSet<>();
        allPaths.addAll(studentLeaf.keySet());
        allPaths.addAll(templateLeaf.keySet());

        for (String path : allPaths) {
            if (NODE_TITLE_PATH.equals(path) || path.startsWith(NODE_TITLE_PATH + ".")) {
                continue;
            }
            Object a = studentLeaf.get(path);
            Object b = templateLeaf.get(path);
            if (!Objects.equals(a, b) && !isPathAllowed(path, editableFields)) {
                throw new BusinessException("task_config_violation", "节点字段不允许修改: " + nodeId + " -> " + path);
            }
        }
    }

    private boolean isPathAllowed(String changedPath, List<String> allowedPaths) {
        if (allowedPaths == null) {
            return false;
        }
        for (String allowed : allowedPaths) {
            if (allowed == null || allowed.isBlank()) {
                continue;
            }
            if (changedPath.equals(allowed) || changedPath.startsWith(allowed + ".")) {
                return true;
            }
        }
        return false;
    }

    private void collectLeafValues(Object obj, String path, Map<String, Object> out) {
        if (obj instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (entry.getKey() == null) continue;
                String key = String.valueOf(entry.getKey());
                String nextPath = path == null || path.isBlank() ? key : path + "." + key;
                collectLeafValues(entry.getValue(), nextPath, out);
            }
            return;
        }
        out.put(path, obj);
    }

    private GraphConfigDTO.NodeConfig resolveRule(GraphConfigDTO graphConfig, String nodeId, String nodeType) {
        if (graphConfig == null) return null;
        if (graphConfig.getNodes() != null && nodeId != null && graphConfig.getNodes().containsKey(nodeId)) {
            return graphConfig.getNodes().get(nodeId);
        }
        if (graphConfig.getDefaultRules() != null && nodeType != null && graphConfig.getDefaultRules().containsKey(nodeType)) {
            return graphConfig.getDefaultRules().get(nodeType);
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> extractGraph(Map<String, Object> wrapper) {
        if (wrapper == null) return Map.of();

        Map<String, Object> actualGraph = wrapper;
        if (wrapper.containsKey("workflow")) {
            Object workflowObj = wrapper.get("workflow");
            if (workflowObj instanceof Map<?, ?> workflow) {
                Object graphObj = workflow.get("graph");
                if (graphObj instanceof Map<?, ?> graph) {
                    actualGraph = (Map<String, Object>) graph;
                }
            }
        } else if (wrapper.containsKey("graph")) {
            Object graphObj = wrapper.get("graph");
            if (graphObj instanceof Map<?, ?> graph) {
                actualGraph = (Map<String, Object>) graph;
            }
        }
        return actualGraph != null ? actualGraph : Map.of();
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> getNodes(Map<String, Object> graph) {
        if (graph == null) return List.of();
        Object nodesObj = graph.get("nodes");
        if (nodesObj instanceof List<?> nodes) {
            return (List<Map<String, Object>>) nodes;
        }
        return List.of();
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> getEdges(Map<String, Object> graph) {
        if (graph == null) return List.of();
        Object edgesObj = graph.get("edges");
        if (edgesObj instanceof List<?> edges) {
            return (List<Map<String, Object>>) edges;
        }
        return List.of();
    }

    private Set<String> getNodeIds(Map<String, Object> graph) {
        Set<String> ids = new HashSet<>();
        for (Map<String, Object> node : getNodes(graph)) {
            Object idObj = node.get("id");
            if (idObj != null) ids.add(String.valueOf(idObj));
        }
        return ids;
    }

    private Set<String> getEdgeSignatures(Map<String, Object> graph) {
        Set<String> sig = new HashSet<>();
        for (Map<String, Object> edge : getEdges(graph)) {
            String source = String.valueOf(edge.get("source"));
            String target = String.valueOf(edge.get("target"));
            String sourceHandle = String.valueOf(edge.getOrDefault("sourceHandle", ""));
            String targetHandle = String.valueOf(edge.getOrDefault("targetHandle", ""));
            sig.add(source + "->" + target + "|" + sourceHandle + "|" + targetHandle);
        }
        return sig;
    }

    private Map<String, Map<String, Object>> indexNodesById(Map<String, Object> graph) {
        Map<String, Map<String, Object>> map = new HashMap<>();
        for (Map<String, Object> node : getNodes(graph)) {
            Object idObj = node.get("id");
            if (idObj != null) {
                map.put(String.valueOf(idObj), node);
            }
        }
        return map;
    }

    @SuppressWarnings("unchecked")
    private String getNodeType(Map<String, Object> node) {
        if (node == null) return null;
        Object typeObj = node.get("type");
        if (typeObj instanceof String s && !s.isBlank()) {
            return s;
        }
        Object dataObj = node.get("data");
        if (dataObj instanceof Map<?, ?> data) {
            Object dataType = data.get("type");
            if (dataType instanceof String s && !s.isBlank()) {
                return s;
            }
            Object originalType = data.get("originalType");
            if (originalType instanceof String s && !s.isBlank()) {
                return s;
            }
            Object nodeType = data.get("node_type");
            if (nodeType instanceof String s && !s.isBlank()) {
                return s;
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> safeMap(Object obj) {
        if (obj instanceof Map<?, ?> map) {
            return (Map<String, Object>) map;
        }
        return Map.of();
    }
}
