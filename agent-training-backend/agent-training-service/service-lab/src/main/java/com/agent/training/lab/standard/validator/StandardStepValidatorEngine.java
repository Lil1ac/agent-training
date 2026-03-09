package com.agent.training.lab.standard.validator;

import com.agent.training.lab.standard.dto.StandardStepProtocolDTO;
import com.agent.training.lab.standard.dto.StepValidationResultDTO;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 标准模式步骤校验引擎。协议固定：NODE_EXISTS、EDGE_EXISTS、FIELD_EQUALS；
 * 字段路径为 data.xxx（如 data.prompt_template、data.agent_parameters.tools）。
 */
public final class StandardStepValidatorEngine {

    /** 字段路径类型，决定「有期望值时的比较方式」与「无期望值时的已配置判定」。 */
    private enum FieldPathKind {
        AGENT_TOOLS,   // data.agent_parameters.tools
        PROMPT_WHOLE,  // data.prompt_template
        DATASET_IDS,   // data.dataset_ids（知识检索节点）
        VARIABLES,     // data.variables（例如模板转换节点的变量映射）
        OTHER
    }

    private static final String DATA_PREFIX = "data.";

    private static String defaultMessage(StandardStepProtocolDTO.ValidatorDTO v, String fallback) {
        return v.getMessage() != null ? v.getMessage() : fallback;
    }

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
                    default -> {}
                }
            }
        }
        result.setPassed(errors.isEmpty());
        result.setErrors(errors);
        return result;
    }

    private void validateNodeExists(StandardStepProtocolDTO.ValidatorDTO v, Map<String, Object> graphData,
                                    List<StepValidationResultDTO.ValidationErrorDTO> errors) {
        String nodeId = v.getNodeId();
        if (nodeId == null || nodeId.isBlank()) return;
        Map<String, Object> node = GraphDataHelper.getNodeById(graphData, nodeId);
        if (node == null) {
            addError(errors, v, "NODE_EXISTS", null, nodeId, defaultMessage(v, "节点不存在"),
                v.getNodeType(), null, null);
            return;
        }
        String expectedType = v.getNodeType();
        if (expectedType != null && !expectedType.isBlank()) {
            String actualType = GraphDataHelper.getNodeType(node);
            if (actualType == null || !expectedType.equalsIgnoreCase(actualType)) {
                String name = GraphDataHelper.getNodeDisplayName(node);
                addError(errors, v, "NODE_EXISTS", null, nodeId, defaultMessage(v, "节点「" + name + "」类型应为: " + expectedType),
                    expectedType, null, null);
            }
        }
    }

    private void validateEdgeExists(StandardStepProtocolDTO.ValidatorDTO v, Map<String, Object> graphData,
                                    List<StepValidationResultDTO.ValidationErrorDTO> errors) {
        String sourceNodeId = v.getSourceNodeId();
        String targetNodeId = v.getTargetNodeId();
        if (sourceNodeId == null || sourceNodeId.isBlank() || targetNodeId == null || targetNodeId.isBlank()) return;
        for (Map<String, Object> edge : GraphDataHelper.getEdges(graphData)) {
            String source = edge.get("source") != null ? String.valueOf(edge.get("source")) : null;
            String target = edge.get("target") != null ? String.valueOf(edge.get("target")) : null;
            if (sourceNodeId.equals(source) && targetNodeId.equals(target)) return;
        }
        Map<String, Map<String, Object>> index = GraphDataHelper.indexNodesById(graphData);
        String srcName = GraphDataHelper.getNodeDisplayName(index.get(sourceNodeId));
        String tgtName = GraphDataHelper.getNodeDisplayName(index.get(targetNodeId));
        if (srcName == null) srcName = "源节点";
        if (tgtName == null) tgtName = "目标节点";
        addError(errors, v, "EDGE_EXISTS", null, null, defaultMessage(v, "缺少连线: " + srcName + " -> " + tgtName),
            null, v.getSourceNodeType(), v.getTargetNodeType());
    }

    private void validateFieldEquals(StandardStepProtocolDTO.ValidatorDTO v, Map<String, Object> graphData,
                                     List<StepValidationResultDTO.ValidationErrorDTO> errors) {
        String nodeId = v.getNodeId() != null ? String.valueOf(v.getNodeId()).trim() : null;
        String fieldPath = v.getFieldPath();
        if (nodeId == null || nodeId.isBlank() || fieldPath == null || fieldPath.isBlank()) return;

        Map<String, Object> node = GraphDataHelper.getNodeById(graphData, nodeId);
        if (node == null) {
            addError(errors, v, "FIELD_EQUALS", fieldPath, nodeId, defaultMessage(v, "请添加本步要求的节点并配置字段 " + fieldPath),
                v.getNodeType(), null, null);
            return;
        }
        String name = GraphDataHelper.getNodeDisplayName(node);
        Map<String, Object> data = GraphDataHelper.getNodeData(node);
        Object actual = GraphDataHelper.getFieldValueFromNodeData(data, fieldPath);
        FieldPathKind kind = resolveFieldPathKind(fieldPath);

        if (v.getEqualsTo() != null) {
            if (!valueMatches(kind, actual, v.getEqualsTo())) {
                String nodeTypeForDisplay = v.getNodeType() != null ? v.getNodeType() : GraphDataHelper.getNodeType(node);
                addError(errors, v, "FIELD_EQUALS", fieldPath, nodeId, defaultMessage(v, "节点「" + name + "」的 " + fieldPath + " 应为: " + v.getEqualsTo()),
                    nodeTypeForDisplay, null, null);
            }
            return;
        }

        boolean configured = kind == FieldPathKind.VARIABLES && isVariableAggregatorNode(data)
            ? isVariableAggregatorVariablesConfigured(data)
            : isConfigured(kind, actual);
        if (!configured) {
            String nodeTypeForDisplay = v.getNodeType() != null ? v.getNodeType() : GraphDataHelper.getNodeType(node);
            addError(errors, v, "FIELD_EQUALS", fieldPath, nodeId, defaultMessage(v, "请配置节点「" + name + "」的字段 " + fieldPath),
                nodeTypeForDisplay, null, null);
        }
    }

    private static FieldPathKind resolveFieldPathKind(String fieldPath) {
        if (fieldPath == null) return FieldPathKind.OTHER;
        String path = fieldPath.startsWith(DATA_PREFIX) ? fieldPath.substring(DATA_PREFIX.length()) : fieldPath;
        if ("agent_parameters.tools".equals(path)) return FieldPathKind.AGENT_TOOLS;
        if ("prompt_template".equals(path)) return FieldPathKind.PROMPT_WHOLE;
        if ("dataset_ids".equals(path)) return FieldPathKind.DATASET_IDS;
        if ("variables".equals(path)) return FieldPathKind.VARIABLES;
        return FieldPathKind.OTHER;
    }

    private static boolean valueMatches(FieldPathKind kind, Object actual, Object expected) {
        return switch (kind) {
            case AGENT_TOOLS -> toolsValueEquals(actual, expected);
            case PROMPT_WHOLE -> GraphDataHelper.promptTemplateListEquals(actual, expected);
            case DATASET_IDS -> datasetIdsEquals(actual, expected);
            case VARIABLES -> variablesEquals(actual, expected);
            case OTHER -> fieldValueEquals(actual, GraphDataHelper.unwrapDifyFieldValue(expected));
        };
    }

    private static boolean isConfigured(FieldPathKind kind, Object actual) {
        return switch (kind) {
            case AGENT_TOOLS -> isToolsConfigured(actual);
            case PROMPT_WHOLE -> GraphDataHelper.isPromptTemplateListConfigured(actual);
            case DATASET_IDS -> isDatasetIdsConfigured(actual);
            case VARIABLES -> isVariablesConfigured(actual);
            case OTHER -> isFieldConfigured(actual);
        };
    }

    private static void addError(List<StepValidationResultDTO.ValidationErrorDTO> errors,
                                 StandardStepProtocolDTO.ValidatorDTO v, String code, String fieldPath, String nodeId, String message) {
        addError(errors, v, code, fieldPath, nodeId, message, null, null, null);
    }

    private static void addError(List<StepValidationResultDTO.ValidationErrorDTO> errors,
                                 StandardStepProtocolDTO.ValidatorDTO v, String code, String fieldPath, String nodeId, String message,
                                 String nodeType, String sourceNodeType, String targetNodeType) {
        StepValidationResultDTO.ValidationErrorDTO e = new StepValidationResultDTO.ValidationErrorDTO();
        e.setCode(code);
        e.setFieldPath(fieldPath);
        e.setNodeId(nodeId);
        e.setMessage(message);
        if (nodeType != null) e.setNodeType(nodeType);
        if (sourceNodeType != null) e.setSourceNodeType(sourceNodeType);
        if (targetNodeType != null) e.setTargetNodeType(targetNodeType);
        errors.add(e);
    }

    private static boolean fieldValueEquals(Object actual, Object expected) {
        if (actual == null && expected == null) return true;
        if (actual == null || expected == null) return false;
        if (actual instanceof String a && expected instanceof String e) {
            return normalizeNewlines(a).trim().equalsIgnoreCase(normalizeNewlines(e).trim());
        }
        return java.util.Objects.equals(actual, expected);
    }

    private static String normalizeNewlines(String s) {
        if (s == null) return null;
        // 将 \r\n / \r 统一为 \n，避免不同环境换行符导致“看起来一样”却比较失败
        return s.replace("\r\n", "\n").replace('\r', '\n');
    }

    private static Set<String> normalizeToolsToKeySet(Object value) {
        Object raw = GraphDataHelper.unwrapDifyFieldValue(value);
        if (raw == null || !(raw instanceof List<?> list)) return Set.of();
        Set<String> keys = new HashSet<>();
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> map)) continue;
            String provider = map.get("provider_name") != null ? String.valueOf(map.get("provider_name")).trim() : "";
            String tool = map.get("tool_name") != null ? String.valueOf(map.get("tool_name")).trim() : "";
            if (!provider.isEmpty() || !tool.isEmpty()) keys.add(provider + "/" + tool);
        }
        return keys;
    }

    private static boolean toolsValueEquals(Object actual, Object expected) {
        return normalizeToolsToKeySet(actual).equals(normalizeToolsToKeySet(expected));
    }

    private static boolean isToolsConfigured(Object value) {
        Object raw = GraphDataHelper.unwrapDifyFieldValue(value);
        return raw instanceof List<?> list && !list.isEmpty();
    }

    private static boolean isFieldConfigured(Object value) {
        if (value == null) return false;
        if (value instanceof List<?> list) return !list.isEmpty();
        if (value instanceof Map<?, ?> map) return !map.isEmpty();
        if (value instanceof String s) return !s.isBlank();
        return true;
    }

    private static Set<String> normalizeToStringSet(Object value) {
        Object raw = GraphDataHelper.unwrapDifyFieldValue(value);
        if (raw == null || !(raw instanceof List<?> list)) return Set.of();
        Set<String> ids = new HashSet<>();
        for (Object item : list) {
            if (item != null) {
                String s = String.valueOf(item).trim();
                if (!s.isEmpty()) ids.add(s);
            }
        }
        return ids;
    }

    private static boolean datasetIdsEquals(Object actual, Object expected) {
        return normalizeToStringSet(actual).equals(normalizeToStringSet(expected));
    }

    private static boolean isDatasetIdsConfigured(Object value) {
        return !normalizeToStringSet(value).isEmpty();
    }

    /**
     * variables 字段比对，支持两种格式：
     * 1）变量映射（如模板转换节点）：List of Map，每项含 variable、value_selector；
     * 2）变量聚合器：List of [nodeId, varKey]，即 List of 两元组。
     * 相同集合视为相等，忽略顺序。
     */
    private static Set<String> normalizeVariables(Object value) {
        Object raw = GraphDataHelper.unwrapDifyFieldValue(value);
        if (!(raw instanceof List<?> list)) return Set.of();
        Set<String> sig = new HashSet<>();
        for (Object item : list) {
            Object unwrapped = item instanceof Map ? GraphDataHelper.unwrapDifyFieldValue(item) : item;
            if (unwrapped instanceof List<?> pair && pair.size() >= 2) {
                // 变量聚合器格式：[[nodeId, varKey], ...]
                String nodeId = String.valueOf(pair.get(0)).trim();
                String varKey = String.valueOf(pair.get(1)).trim();
                if (nodeId.isEmpty() && varKey.isEmpty()) continue;
                sig.add(nodeId + "|" + varKey);
            } else if (unwrapped instanceof Map<?, ?> map) {
                Object var = map.get("variable");
                Object selector = map.get("value_selector");
                String v = var != null ? String.valueOf(var).trim() : "";
                String sel = selector != null ? String.valueOf(selector).trim() : "";
                if (v.isEmpty() && sel.isEmpty()) continue;
                sig.add(v + "|" + sel);
            }
        }
        return sig;
    }

    private static boolean variablesEquals(Object actual, Object expected) {
        return normalizeVariables(actual).equals(normalizeVariables(expected));
    }

    private static boolean isVariablesConfigured(Object value) {
        return !normalizeVariables(value).isEmpty();
    }

    /** 是否为变量聚合器节点（data.type === "variable-aggregator"）。 */
    private static boolean isVariableAggregatorNode(Map<String, Object> data) {
        if (data == null) return false;
        Object type = data.get("type");
        return "variable-aggregator".equals(type != null ? String.valueOf(type).trim() : "");
    }

    /**
     * 变量聚合器 DSL：data.variables 为 [[nodeId, varKey], ...]；
     * 当 group_enabled 时也可用 data.advanced_settings.groups[].variables。
     * 任一处有至少一对有效 [nodeId, varKey] 即视为已配置。
     */
    @SuppressWarnings("unchecked")
    private static boolean isVariableAggregatorVariablesConfigured(Map<String, Object> data) {
        if (data == null) return false;
        Object raw = data.get("variables");
        if (raw != null && !normalizeVariableAggregatorVariablesList(raw).isEmpty()) return true;
        Object adv = data.get("advanced_settings");
        if (!(adv instanceof Map)) return false;
        Map<String, Object> advMap = (Map<String, Object>) adv;
        if (!Boolean.TRUE.equals(advMap.get("group_enabled"))) return false;
        Object groups = advMap.get("groups");
        if (!(groups instanceof List<?> list)) return false;
        for (Object g : list) {
            if (!(g instanceof Map)) continue;
            Object vars = ((Map<String, Object>) g).get("variables");
            if (vars != null && !normalizeVariableAggregatorVariablesList(vars).isEmpty()) return true;
        }
        return false;
    }

    /**
     * 将变量聚合器 variables 转为 "nodeId|varKey" 集合。
     * DSL 格式：[[ "1772293463253", "result" ], [ "1772293465741", "result" ]]。
     */
    private static Set<String> normalizeVariableAggregatorVariablesList(Object value) {
        Object raw = GraphDataHelper.unwrapDifyFieldValue(value);
        if (!(raw instanceof List<?> list)) return Set.of();
        Set<String> sig = new HashSet<>();
        for (Object item : list) {
            Object unwrapped = item instanceof Map<?, ?> ? GraphDataHelper.unwrapDifyFieldValue(item) : item;
            if (!(unwrapped instanceof List<?> pair) || pair.size() < 2) continue;
            String nodeId = String.valueOf(pair.get(0)).trim();
            String varKey = String.valueOf(pair.get(1)).trim();
            if (nodeId.isEmpty() && varKey.isEmpty()) continue;
            sig.add(nodeId + "|" + varKey);
        }
        return sig;
    }
}
