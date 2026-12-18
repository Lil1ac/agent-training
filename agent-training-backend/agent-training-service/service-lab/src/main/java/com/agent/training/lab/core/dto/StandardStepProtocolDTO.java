package com.agent.training.lab.core.dto;

import lombok.Data;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Data
public class StandardStepProtocolDTO {
    private String mode;
    private UUID taskId;
    private String version;
    private List<StepDTO> steps;

    @Data
    public static class StepDTO {
        private String stepId;
        private Integer index;
        private String title;
        private String guide;
        private PolicyDTO policy;
        private List<ValidatorDTO> validators;
    }

    @Data
    public static class PolicyDTO {
        private Boolean allowMoveNode;
        private Boolean allowDeleteNode;
        /** 本步可编辑的节点 ID 列表 */
        private List<String> allowEditNodeIds;
        /** 本步为「添加节点」时，要添加的节点在答案图中的 ID */
        private String targetNodeId;
        private List<ConnectRuleDTO> allowConnect;
        /** 按 nodeId 的可编辑字段路径 */
        private Map<String, List<String>> editableFields;
    }

    @Data
    public static class ConnectRuleDTO {
        /** 边的 source/target 节点 ID */
        private String sourceNodeId;
        /** 普通连线可省略，分支按工作流的 port 精确匹配。 */
        private String sourceHandle;
        private String targetNodeId;
    }

    @Data
    public static class ValidatorDTO {
        private String type;
        private String message;

        /** NODE_EXISTS 可选：校验节点类型是否一致 */
        private String nodeType;

        /** FIELD_EQUALS 字段路径与期望值 */
        private String fieldPath;
        private Object equalsTo;

        /** 按 ID：NODE_EXISTS(nodeId[, type])、EDGE_EXISTS(sourceId,targetId)、FIELD_EQUALS(nodeId, fieldPath, value) */
        private String nodeId;
        private String sourceNodeId;
        /** 普通连线可省略，分支按工作流的 port 精确匹配。 */
        private String sourceHandle;
        private String targetNodeId;
        /** EDGE_EXISTS 时用于展示：源/目标节点类型，便于前端展示「请连接「LLM」→「知识库检索」」 */
        private String sourceNodeType;
        private String targetNodeType;
    }
}
