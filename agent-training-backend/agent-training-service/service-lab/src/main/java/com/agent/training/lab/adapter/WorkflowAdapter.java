package com.agent.training.lab.adapter;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.task.dto.GraphConfigDTO;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@Slf4j
public class WorkflowAdapter {

    private final ObjectMapper objectMapper = new ObjectMapper();

    private static final Pattern VARIABLE_PATTERN = Pattern.compile("\\{\\{#([a-zA-Z0-9_\\-]+)\\..*?#\\}\\}");
    /** 节点名称字段路径，始终允许学生修改并参与合并，不依赖 editableFields */
    private static final String NODE_TITLE_PATH = "data.title";

    public String mergeWorkflow(Map<String, Object> templateGraph, String studentJson, GraphConfigDTO config) {
        log.info("=== 开始执行工作流合并 (Workflow Merge) ===");
        try {
            log.info("[1. 老师模板 (templateGraph)]: {}", objectMapper.writeValueAsString(templateGraph));
        } catch (JsonProcessingException e) {
            log.warn("无法序列化模板图数据用于日志记录");
        }
        log.info("[2. 学生提交 (studentJson)]: {}", studentJson);
        log.info("3. 权限配置 (config)]: {}", config);
        try {
            JsonNode templateRoot = objectMapper.valueToTree(templateGraph);
            JsonNode studentRoot = objectMapper.readTree(studentJson);

            JsonNode templateGraphNode = templateRoot.path("graph");
            if (templateGraphNode.isMissingNode()) {
                if (templateRoot.has("workflow")) {
                    templateGraphNode = templateRoot.path("workflow").path("graph");
                } else if (templateRoot.has("nodes")) {
                    templateGraphNode = templateRoot;
                }
            }

            ArrayNode templateNodes = (ArrayNode) templateGraphNode.path("nodes");

            JsonNode studentGraphNode = studentRoot.path("graph");
            if (studentGraphNode.isMissingNode()) {
                if (studentRoot.has("workflow")) {
                    studentGraphNode = studentRoot.path("workflow").path("graph");
                } else {
                    studentGraphNode = studentRoot;
                }
            }
            ArrayNode studentNodes = (ArrayNode) studentGraphNode.path("nodes");

            log.info("模板节点数量: {}, 学生提交节点数量: {}",
                    templateNodes != null ? templateNodes.size() : 0,
                    studentNodes != null ? studentNodes.size() : 0);

            if (templateNodes.isMissingNode() || studentNodes.isMissingNode()) {
                if (templateNodes.isMissingNode()) {
                    log.warn("模板中未找到节点列表，直接返回原模板");
                    return objectMapper.writeValueAsString(templateGraph);
                }
            }

            Map<String, ObjectNode> templateNodeMap = new HashMap<>();
            Set<String> allTemplateNodeIds = new HashSet<>();
            if (templateNodes != null) {
                for (JsonNode node : templateNodes) {
                    if (node.has("id")) {
                        String id = node.get("id").asText();
                        templateNodeMap.put(id, (ObjectNode) node);
                        allTemplateNodeIds.add(id);
                    }
                }
            }

            // 校验新节点变量引用时，允许引用「模板节点 + 本批提交中的所有节点」，避免同批新节点互相引用被误判
            Set<String> validNodeIdsForVariableRef = new HashSet<>(allTemplateNodeIds);
            if (studentNodes != null) {
                for (JsonNode sNode : studentNodes) {
                    if (sNode.has("id")) {
                        validNodeIdsForVariableRef.add(sNode.get("id").asText());
                    }
                }
            }

            if (studentNodes != null) {
                for (JsonNode sNode : studentNodes) {
                    String nodeId = sNode.path("id").asText();
                    ObjectNode tNode = templateNodeMap.get(nodeId);

                    if (tNode != null) {
                        log.debug("正在合并已存在节点: {}", nodeId);
                        mergeNode(tNode, sNode, config, validNodeIdsForVariableRef);
                    } else {
                        log.info("学生尝试添加新节点: {}", nodeId);
                        boolean allowAdd = true;
                        if (config != null && config.getGlobal() != null) {
                            if (Boolean.FALSE.equals(config.getGlobal().getAllowAddNode())) {
                                allowAdd = false;
                            }
                        }

                        if (allowAdd) {
                            if (templateNodes != null) {
                                validateVariableReferences(sNode, validNodeIdsForVariableRef);
                                templateNodes.add(sNode);
                                allTemplateNodeIds.add(nodeId);
                                log.info("新节点 {} 添加成功", nodeId);
                            }
                        } else {
                            log.warn("拒绝添加新节点: {} (全局配置 allowAddNode=false)", nodeId);
                            throw new BusinessException("unauthorized_action", "Adding new nodes is not allowed.");
                        }
                    }
                }
            }

            boolean allowDelete = true;
            if (config != null && config.getGlobal() != null) {
                if (Boolean.FALSE.equals(config.getGlobal().getAllowDeleteNode())) {
                    allowDelete = false;
                }
            }

            if (allowDelete) {
                Set<String> studentNodeIds = new HashSet<>();
                if (studentNodes != null) {
                    for (JsonNode node : studentNodes) {
                        studentNodeIds.add(node.path("id").asText());
                    }
                }

                if (templateNodes != null) {
                    Iterator<JsonNode> it = templateNodes.iterator();
                    while (it.hasNext()) {
                        JsonNode node = it.next();
                        String nodeId = node.path("id").asText();
                        if (!studentNodeIds.contains(nodeId)) {
                            if (config != null && config.getNodes() != null) {
                                GraphConfigDTO.NodeConfig nodeConfig = config.getNodes().get(nodeId);
                                if (nodeConfig != null && Boolean.FALSE.equals(nodeConfig.getAllowDelete())) {
                                    log.warn("拒绝删除节点: {} (节点级配置 allowDelete=false)", nodeId);
                                    throw new BusinessException("unauthorized_action", "Deleting this node is not allowed.");
                                }
                            }
                            log.info("移除节点: {} (学生提交中未包含且全局允许删除)", nodeId);
                            it.remove();
                        }
                    }
                }
            } else {
                log.debug("保留未提交的节点 (底色涂抹策略)");
            }

            boolean allowChangeEdge = true;
            if (config != null && config.getGlobal() != null) {
                if (Boolean.FALSE.equals(config.getGlobal().getAllowChangeEdge())) {
                    allowChangeEdge = false;
                }
            }

            if (allowChangeEdge) {
                JsonNode studentEdges = studentGraphNode.path("edges");
                if (!studentEdges.isMissingNode() && studentEdges.isArray()) {
                    log.info("合并连线: 更新为学生提交的连线 (数量: {})", studentEdges.size());
                    if (templateGraphNode instanceof ObjectNode) {
                        ((ObjectNode) templateGraphNode).set("edges", studentEdges);
                    } else {
                        log.warn("无法更新连线: templateGraphNode 不是 ObjectNode");
                    }
                }
            } else {
                log.info("跳过连线合并 (allowChangeEdge=false)");
            }

            log.info("工作流合并后如下: {}", objectMapper.writeValueAsString(templateRoot));
            return objectMapper.writeValueAsString(templateRoot);

        } catch (JsonProcessingException e) {
            log.error("合并工作流 JSON 失败", e);
            throw new RuntimeException("Workflow merge failed", e);
        }
    }

    private void mergeNode(ObjectNode tNode, JsonNode sNode, GraphConfigDTO config, Set<String> validNodeIds) {
        String nodeId = tNode.get("id").asText();
        String nodeType = tNode.path("data").path("type").asText();
        if (nodeType.isEmpty()) {
            nodeType = tNode.path("type").asText();
        }

        boolean lockPosition = false;
        if (config != null && config.getNodes() != null) {
            GraphConfigDTO.NodeConfig nodeConfig = config.getNodes().get(nodeId);
            if (nodeConfig != null && Boolean.TRUE.equals(nodeConfig.getLockPosition())) {
                lockPosition = true;
            }
        }

        if (!lockPosition) {
            if (sNode.has("position")) tNode.set("position", sNode.get("position"));
            if (sNode.has("width")) tNode.set("width", sNode.get("width"));
            if (sNode.has("height")) tNode.set("height", sNode.get("height"));
        }

        boolean hasRule = false;
        if (config != null) {
            if (config.getNodes() != null && config.getNodes().containsKey(nodeId)) {
                hasRule = true;
            } else if (config.getDefaultRules() != null && config.getDefaultRules().containsKey(nodeType)) {
                hasRule = true;
            }
        }

        if (!hasRule) {
            log.debug("节点 {} 未命中限制规则，执行全量合并", nodeId);
            recursiveMerge(tNode, sNode, validNodeIds);
            return;
        }

        List<String> editableFields = getEditableFields(nodeId, nodeType, config);

        log.debug("节点 {} (类型: {}) 可编辑字段: {}", nodeId, nodeType, editableFields);

        if (editableFields != null && !editableFields.isEmpty()) {
            for (String fieldPath : editableFields) {
                JsonNode sValue = getNodeByPath(sNode, fieldPath);
                if (sValue != null && !sValue.isMissingNode()) {
                    validateVariableReferences(sValue, validNodeIds);
                    setFieldByPath(tNode, fieldPath, sValue);
                    log.info("节点 {} 字段更新: {} -> {}", nodeId, fieldPath, sValue.toString());
                }
            }
        }
        JsonNode sTitle = getNodeByPath(sNode, NODE_TITLE_PATH);
        if (sTitle != null && !sTitle.isMissingNode()) {
            setFieldByPath(tNode, NODE_TITLE_PATH, sTitle);
            log.debug("节点 {} 名称始终可编辑，已合并: {}", nodeId, sTitle.asText(""));
        }
    }

    private void recursiveMerge(ObjectNode target, JsonNode source, Set<String> validNodeIds) {
        Iterator<String> fieldNames = source.fieldNames();
        while (fieldNames.hasNext()) {
            String fieldName = fieldNames.next();
            JsonNode sourceField = source.get(fieldName);
            JsonNode targetField = target.get(fieldName);

            if (sourceField.isObject() && targetField != null && targetField.isObject()) {
                recursiveMerge((ObjectNode) targetField, sourceField, validNodeIds);
            } else {
                validateVariableReferences(sourceField, validNodeIds);
                target.set(fieldName, sourceField);
            }
        }
    }

    private JsonNode getNodeByPath(JsonNode root, String path) {
        String[] parts = path.split("\\.");
        JsonNode current = root;
        for (String part : parts) {
            current = current.path(part);
            if (current.isMissingNode()) {
                return null;
            }
        }
        return current;
    }

    private void setFieldByPath(ObjectNode root, String path, JsonNode value) {
        String[] parts = path.split("\\.");
        ObjectNode current = root;

        for (int i = 0; i < parts.length - 1; i++) {
            String part = parts[i];
            JsonNode next = current.path(part);
            if (next.isMissingNode() || !next.isObject()) {
                next = current.putObject(part);
            }
            current = (ObjectNode) next;
        }

        String lastPart = parts[parts.length - 1];
        current.set(lastPart, value);
    }

    private List<String> getEditableFields(String nodeId, String nodeType, GraphConfigDTO config) {
        if (config == null) return Collections.emptyList();

        if (config.getNodes() != null && config.getNodes().containsKey(nodeId)) {
            GraphConfigDTO.NodeConfig nodeConfig = config.getNodes().get(nodeId);
            if (nodeConfig != null && nodeConfig.getEditableFields() != null) {
                return nodeConfig.getEditableFields();
            }
        }

        if (config.getDefaultRules() != null && config.getDefaultRules().containsKey(nodeType)) {
            GraphConfigDTO.NodeConfig typeConfig = config.getDefaultRules().get(nodeType);
            if (typeConfig != null && typeConfig.getEditableFields() != null) {
                return typeConfig.getEditableFields();
            }
        }

        return Collections.emptyList();
    }

    private void validateVariableReferences(JsonNode node, Set<String> validNodeIds) {
        if (node.isTextual()) {
            validateVariableReferences(node.asText(), validNodeIds);
        } else if (node.isArray()) {
            for (JsonNode item : node) {
                validateVariableReferences(item, validNodeIds);
            }
        } else if (node.isObject()) {
            JsonNode valueSelector = node.get("value_selector");
            if (valueSelector != null && valueSelector.isArray() && valueSelector.size() > 0) {
                JsonNode first = valueSelector.get(0);
                if (first != null && first.isTextual()) {
                    String referencedNodeId = first.asText();
                    if (!"sys".equals(referencedNodeId)
                            && !"conversation".equals(referencedNodeId)
                            && !"env".equals(referencedNodeId)
                            && !validNodeIds.contains(referencedNodeId)) {
                        log.error("检测到非法变量引用 (value_selector): {} (目标节点不存在)", referencedNodeId);
                        throw new BusinessException("invalid_variable_reference",
                                "Referenced node ID does not exist: " + referencedNodeId);
                    }
                }
            }
            Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
            while (fields.hasNext()) {
                validateVariableReferences(fields.next().getValue(), validNodeIds);
            }
        }
    }

    private void validateVariableReferences(String text, Set<String> validNodeIds) {
        Matcher matcher = VARIABLE_PATTERN.matcher(text);
        while (matcher.find()) {
            String referencedNodeId = matcher.group(1);
            if ("sys".equals(referencedNodeId) || "conversation".equals(referencedNodeId) || "env".equals(referencedNodeId)) {
                continue;
            }

            if (!validNodeIds.contains(referencedNodeId)) {
                log.error("检测到非法变量引用: {} (目标节点不存在)", referencedNodeId);
                throw new BusinessException("invalid_variable_reference",
                        "Referenced node ID does not exist: " + referencedNodeId);
            }
        }
    }
}
