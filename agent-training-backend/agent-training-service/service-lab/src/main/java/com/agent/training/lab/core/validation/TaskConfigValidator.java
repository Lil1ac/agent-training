package com.agent.training.lab.core.validation;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.task.dto.TaskDTO;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
public class TaskConfigValidator {

    private static final String NODE_TYPE_ANSWER = "answer";
    private static final String APP_MODE_CHATFLOW = "advanced-chat";

    public void validate(TaskDTO task, Map<String, Object> studentGraphWrapper) {
        if (task == null) {
            throw new BusinessException("task_not_found", "任务不存在，无法校验");
        }
        Map<String, Object> studentGraph = extractGraph(studentGraphWrapper);
        validateAnswerNodeOnlyForChatflow(task, studentGraph);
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
