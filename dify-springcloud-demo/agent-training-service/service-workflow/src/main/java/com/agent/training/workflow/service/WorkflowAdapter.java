package com.agent.training.workflow.service;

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
    
    // Regex to match Dify variable references like {{#1768798461324.text#}}
    private static final Pattern VARIABLE_PATTERN = Pattern.compile("\\{\\{#([a-zA-Z0-9_\\-]+)\\..*?#\\}\\}");

    /**
     * 将学生提交的简化 JSON 与 老师预设的模板 JSON 合并
     *
     * @param templateGraph 老师定义的完整 Dify DSL (Map结构)
     * @param studentJson   学生提交的 SimpleGraph (JSON字符串)
     * @param config        图配置（包含权限控制）
     * @return 合并后的合法 Dify DSL (JSON字符串)
     */
    public String mergeWorkflow(Map<String, Object> templateGraph, String studentJson, GraphConfigDTO config) {
        log.info("=== 开始执行工作流合并 (Workflow Merge) ===");
        // 打印原始字符串参数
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

            // 1. 获取节点列表 (路径修复)
            // 修复：使用 path("graph").path("nodes") 安全路径，避免 ClassCastException
            JsonNode templateGraphNode = templateRoot.path("graph");
            if (templateGraphNode.isMissingNode()) {
                // 兼容旧格式 { workflow: { graph: ... } } 或直接 { nodes: ... }
                if (templateRoot.has("workflow")) {
                    templateGraphNode = templateRoot.path("workflow").path("graph");
                } else if (templateRoot.has("nodes")) {
                    templateGraphNode = templateRoot;
                }
            }
            
            ArrayNode templateNodes = (ArrayNode) templateGraphNode.path("nodes");
            
            // 学生提交的也可能包裹在 graph 下
            JsonNode studentGraphNode = studentRoot.path("graph");
            if (studentGraphNode.isMissingNode()) {
                 if (studentRoot.has("workflow")) {
                    studentGraphNode = studentRoot.path("workflow").path("graph");
                 } else {
                    studentGraphNode = studentRoot; // 假设直接是 { nodes: [] }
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

            // 2. 构建 Template 节点 Map 方便查找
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

            // 3. 处理学生提交的节点
            if (studentNodes != null) {
                for (JsonNode sNode : studentNodes) {
                    String nodeId = sNode.path("id").asText();
                    ObjectNode tNode = templateNodeMap.get(nodeId);

                    if (tNode != null) {
                        // 3.1 节点存在：执行合并
                        log.debug("正在合并已存在节点: {}", nodeId);
                        mergeNode(tNode, sNode, config, allTemplateNodeIds);
                    } else {
                        // 3.2 节点不存在：检查是否允许新增
                        log.info("学生尝试添加新节点: {}", nodeId);
                        // 默认允许新增，除非明确禁止
                        boolean allowAdd = true;
                        if (config != null && config.getGlobal() != null) {
                            if (Boolean.FALSE.equals(config.getGlobal().getAllowAddNode())) {
                                allowAdd = false;
                            }
                        }

                        if (allowAdd) {
                            // 允许新增，直接添加到 templateNodes
                            if (templateNodes != null) {
                                // 验证新节点中的变量引用
                                validateVariableReferences(sNode, allTemplateNodeIds);
                                templateNodes.add(sNode);
                                allTemplateNodeIds.add(nodeId); // Add new ID to valid set
                                log.info("新节点 {} 添加成功", nodeId);
                            }
                        } else {
                            log.warn("拒绝添加新节点: {} (全局配置 allowAddNode=false)", nodeId);
                            throw new BusinessException("unauthorized_action", "Adding new nodes is not allowed.");
                        }
                    }
                }
            }

            // 4. 处理删除逻辑 (检查 Template 中有但 Student 中没有的节点)
            // 默认允许删除，除非明确禁止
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
                // 如果不允许删除，但学生提交的 JSON 少了节点，通常意味着学生只是没传那个节点的数据
                // 我们保留原节点不动即可 (底色涂抹)
                log.debug("保留未提交的节点 (底色涂抹策略)");
            }
            
            // 5. 处理 Edges (连线) 的合并逻辑
            boolean allowChangeEdge = true;
            if (config != null && config.getGlobal() != null) {
                if (Boolean.FALSE.equals(config.getGlobal().getAllowChangeEdge())) {
                    allowChangeEdge = false;
                }
            }

            if (allowChangeEdge) {
                JsonNode studentEdges = studentGraphNode.path("edges"); // Use studentGraphNode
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

        // 0. 优先处理通用 UI 属性 (position, width, height)
        // 除非明确锁定位置 (lockPosition=true)，否则始终允许更新位置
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

        // 检查是否存在限制规则
        boolean hasRule = false;
        if (config != null) {
            if (config.getNodes() != null && config.getNodes().containsKey(nodeId)) {
                hasRule = true;
            } else if (config.getDefaultRules() != null && config.getDefaultRules().containsKey(nodeType)) {
                hasRule = true;
            }
        }

        if (!hasRule) {
            // 如果没有限制规则，则允许编辑所有字段 (Recursive Merge)
            log.debug("节点 {} 未命中限制规则，执行全量合并", nodeId);
            recursiveMerge(tNode, sNode, validNodeIds);
            return;
        }

        // 获取该节点的编辑权限 (白名单)
        List<String> editableFields = getEditableFields(nodeId, nodeType, config);
        
        log.debug("节点 {} (类型: {}) 可编辑字段: {}", nodeId, nodeType, editableFields);

        if (editableFields == null || editableFields.isEmpty()) {
            return; // 无权编辑
        }

        for (String fieldPath : editableFields) {
            // 解析路径，例如 "data.prompt_template" 或 "data.title"
            // SimpleGraph 通常应该尽量保持与 Dify 结构一致，但允许简化
            // 这里假设 fieldPath 是相对于 Node 根的路径，如 "data.prompt"
            
            JsonNode sValue = getNodeByPath(sNode, fieldPath);
            if (sValue != null && !sValue.isMissingNode()) {
                // 安全校验：检查变量引用
                validateVariableReferences(sValue, validNodeIds);
                
                // 执行覆盖
                setFieldByPath(tNode, fieldPath, sValue);
                log.info("节点 {} 字段更新: {} -> {}", nodeId, fieldPath, sValue.toString());
            }
        }
    }

    /**
     * 递归合并 JSON 对象 (用于无限制模式)
     */
    private void recursiveMerge(ObjectNode target, JsonNode source, Set<String> validNodeIds) {
        Iterator<String> fieldNames = source.fieldNames();
        while (fieldNames.hasNext()) {
            String fieldName = fieldNames.next();
            JsonNode sourceField = source.get(fieldName);
            JsonNode targetField = target.get(fieldName);

            // 跳过 id, type, position 等基础字段的合并，防止破坏结构? 
            // 不，如果"没有限制"，学生应该能改位置。
            // 但 id 不应改。前端传来的 id 应该是一样的 (mergeNode 逻辑保证了 id 匹配才进这里)
            
            if (sourceField.isObject() && targetField != null && targetField.isObject()) {
                recursiveMerge((ObjectNode) targetField, sourceField, validNodeIds);
            } else {
                // 验证变量引用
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
                // Create missing object
                next = current.putObject(part);
            }
            current = (ObjectNode) next;
        }
        
        String lastPart = parts[parts.length - 1];
        current.set(lastPart, value);
    }

    private List<String> getEditableFields(String nodeId, String nodeType, GraphConfigDTO config) {
        if (config == null) return Collections.emptyList();

        // 1. ID 优先
        if (config.getNodes() != null && config.getNodes().containsKey(nodeId)) {
            GraphConfigDTO.NodeConfig nodeConfig = config.getNodes().get(nodeId);
            if (nodeConfig != null && nodeConfig.getEditableFields() != null) {
                return nodeConfig.getEditableFields();
            }
        }

        // 2. 类型规则
        if (config.getDefaultRules() != null && config.getDefaultRules().containsKey(nodeType)) {
            GraphConfigDTO.NodeConfig typeConfig = config.getDefaultRules().get(nodeType);
            if (typeConfig != null && typeConfig.getEditableFields() != null) {
                return typeConfig.getEditableFields();
            }
        }

        return Collections.emptyList();
    }

    /**
     * 校验变量引用安全性
     * 确保引用的节点 ID 存在于画布中
     */
    private void validateVariableReferences(JsonNode node, Set<String> validNodeIds) {
        // 递归检查所有 Text 字段
        if (node.isTextual()) {
            validateVariableReferences(node.asText(), validNodeIds);
        } else if (node.isArray()) {
            for (JsonNode item : node) {
                validateVariableReferences(item, validNodeIds);
            }
        } else if (node.isObject()) {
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
            // 特殊变量 sys, conversation 等忽略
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
