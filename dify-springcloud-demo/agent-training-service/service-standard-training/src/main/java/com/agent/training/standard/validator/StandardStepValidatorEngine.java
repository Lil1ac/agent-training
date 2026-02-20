package com.agent.training.standard.validator;

import com.agent.training.standard.dto.StandardStepProtocolDTO;
import com.agent.training.standard.dto.StepValidationResultDTO;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;


/**
 * 标准模式步骤校验引擎
 * 仅支持按 ID 的校验：NODE_EXISTS(nodeId[, type])、EDGE_EXISTS(sourceNodeId, targetNodeId)、FIELD_EQUALS(nodeId, fieldPath, value)。
 */
public class StandardStepValidatorEngine {

    /**
     * 执行校验
     *
     * @param step      当前步骤的协议定义（包含 validators 列表）
     * @param graphData 用户当前的图数据（Dify DSL 格式）
     * @return 校验结果（是否通过及错误列表）
     */
    public StepValidationResultDTO validate(StandardStepProtocolDTO.StepDTO step, Map<String, Object> graphData) {
        StepValidationResultDTO result = new StepValidationResultDTO();
        List<StepValidationResultDTO.ValidationErrorDTO> errors = new ArrayList<>();

        if (step == null) {
            result.setPassed(true);
            result.setErrors(errors);
            return result;
        }

        if (step.getValidators() != null) {
            for (StandardStepProtocolDTO.ValidatorDTO v : step.getValidators()) {
                if (v == null || v.getType() == null) continue;
                switch (v.getType()) {
                    case "NODE_EXISTS" -> validateNodeExists(v, graphData, errors);
                    case "EDGE_EXISTS" -> validateEdgeExists(v, graphData, errors);
                    case "FIELD_EQUALS" -> validateFieldEquals(v, graphData, errors);
                    default -> { }
                }
            }
        }

        result.setPassed(errors.isEmpty());
        result.setErrors(errors);
        return result;
    }

    /**
     * 校验器：按 ID 检查节点存在 (NODE_EXISTS)
     * 规则：存在节点 id=nodeId，若指定了 nodeType 则类型也需一致。
     */
    private void validateNodeExists(StandardStepProtocolDTO.ValidatorDTO v, Map<String, Object> graphData,
                                    List<StepValidationResultDTO.ValidationErrorDTO> errors) {
        String nodeId = v.getNodeId();
        if (nodeId == null || nodeId.isBlank()) return;

        Map<String, Map<String, Object>> index = GraphDataHelper.indexNodesById(graphData);
        Map<String, Object> node = index.get(nodeId);
        if (node == null) {
            StepValidationResultDTO.ValidationErrorDTO e = new StepValidationResultDTO.ValidationErrorDTO();
            e.setCode("NODE_EXISTS");
            e.setMessage(v.getMessage() != null ? v.getMessage() : "节点不存在");
            errors.add(e);
            return;
        }
        String expectedType = v.getNodeType();
        if (expectedType != null && !expectedType.isBlank()) {
            String actualType = GraphDataHelper.getNodeType(node);
            if (actualType == null || !expectedType.equalsIgnoreCase(actualType)) {
                String name = GraphDataHelper.getNodeDisplayName(node);
                StepValidationResultDTO.ValidationErrorDTO e = new StepValidationResultDTO.ValidationErrorDTO();
                e.setCode("NODE_EXISTS");
                e.setMessage(v.getMessage() != null ? v.getMessage() : ("节点「" + name + "」类型应为: " + expectedType));
                errors.add(e);
            }
        }
    }

    /**
     * 校验器：连线存在性检查 (EDGE_EXISTS)，仅按 ID。
     */
    private void validateEdgeExists(StandardStepProtocolDTO.ValidatorDTO v, Map<String, Object> graphData,
                                    List<StepValidationResultDTO.ValidationErrorDTO> errors) {
        String sourceNodeId = v.getSourceNodeId();
        String targetNodeId = v.getTargetNodeId();
        if (sourceNodeId == null || sourceNodeId.isBlank() || targetNodeId == null || targetNodeId.isBlank()) return;
        validateEdgeExistsById(sourceNodeId, targetNodeId, v, graphData, errors);
    }

    private void validateEdgeExistsById(String sourceNodeId, String targetNodeId,
                                        StandardStepProtocolDTO.ValidatorDTO v, Map<String, Object> graphData,
                                        List<StepValidationResultDTO.ValidationErrorDTO> errors) {
        for (Map<String, Object> edge : GraphDataHelper.getEdges(graphData)) {
            String source = edge.get("source") != null ? String.valueOf(edge.get("source")) : null;
            String target = edge.get("target") != null ? String.valueOf(edge.get("target")) : null;
            if (sourceNodeId.equals(source) && targetNodeId.equals(target)) {
                return;
            }
        }
        Map<String, Map<String, Object>> nodeIndex = GraphDataHelper.indexNodesById(graphData);
        String srcName = GraphDataHelper.getNodeDisplayName(nodeIndex.get(sourceNodeId));
        String tgtName = GraphDataHelper.getNodeDisplayName(nodeIndex.get(targetNodeId));
        if (srcName == null) srcName = sourceNodeId;
        if (tgtName == null) tgtName = targetNodeId;
        StepValidationResultDTO.ValidationErrorDTO e = new StepValidationResultDTO.ValidationErrorDTO();
        e.setCode("EDGE_EXISTS");
        e.setMessage(v.getMessage() != null ? v.getMessage() : ("缺少连线: " + srcName + " -> " + tgtName));
        errors.add(e);
    }

    /**
     * 校验器：字段已配置检查 (FIELD_EQUALS)，仅按 ID。
     * 只校验「该 ID 的节点存在」且「该字段已配置（非空）」；不做与期望值的类型/内容比较，节点 ID 由前端在添加节点时强制与答案一致。
     */
    private void validateFieldEquals(StandardStepProtocolDTO.ValidatorDTO v, Map<String, Object> graphData,
                                     List<StepValidationResultDTO.ValidationErrorDTO> errors) {
        String nodeId = v.getNodeId();
        String fieldPath = v.getFieldPath();
        if (nodeId == null || nodeId.isBlank() || fieldPath == null || fieldPath.isBlank()) return;

        Map<String, Map<String, Object>> nodeIndex = GraphDataHelper.indexNodesById(graphData);
        Map<String, Object> node = nodeIndex.get(nodeId);
        if (node == null) {
            StepValidationResultDTO.ValidationErrorDTO e = new StepValidationResultDTO.ValidationErrorDTO();
            e.setCode("FIELD_EQUALS");
            e.setFieldPath(fieldPath);
            e.setMessage(v.getMessage() != null ? v.getMessage() : ("请配置该节点的字段 " + fieldPath + "（节点 ID 须与答案一致）"));
            errors.add(e);
            return;
        }
        Map<String, Object> data = GraphDataHelper.getNodeData(node);
        Object actual = GraphDataHelper.deepGet(data, fieldPath);
        boolean configured = isPromptTemplatePath(fieldPath)
                ? isPromptTemplateConfigured(actual)
                : isFieldConfigured(actual);
        if (!configured) {
            String name = GraphDataHelper.getNodeDisplayName(node);
            StepValidationResultDTO.ValidationErrorDTO e = new StepValidationResultDTO.ValidationErrorDTO();
            e.setCode("FIELD_EQUALS");
            e.setFieldPath(fieldPath);
            e.setMessage(v.getMessage() != null ? v.getMessage() : ("请配置节点「" + name + "」的字段 " + fieldPath));
            errors.add(e);
        }
    }

    /** 是否为 prompt 消息列表字段（需校验至少有一条消息且内容非空） */
    private static boolean isPromptTemplatePath(String fieldPath) {
        if (fieldPath == null) return false;
        String normalized = fieldPath.startsWith("data.") ? fieldPath.substring(5) : fieldPath;
        return "prompt_template".equals(normalized);
    }

    /** prompt_template 视为已配置：非空列表且至少有一条消息的 text 非空 */
    private static boolean isPromptTemplateConfigured(Object value) {
        if (value == null || !(value instanceof List<?> list) || list.isEmpty()) return false;
        for (Object item : list) {
            if (!(item instanceof Map<?, ?>)) continue;
            Object text = ((Map<?, ?>) item).get("text");
            if (text != null && !String.valueOf(text).isBlank()) return true;
        }
        return false;
    }

    private static boolean isFieldConfigured(Object value) {
        if (value == null) return false;
        if (value instanceof List<?> list) return !list.isEmpty();
        if (value instanceof Map<?, ?> map) return !map.isEmpty();
        if (value instanceof String s) return !s.isBlank();
        return true;
    }
}
