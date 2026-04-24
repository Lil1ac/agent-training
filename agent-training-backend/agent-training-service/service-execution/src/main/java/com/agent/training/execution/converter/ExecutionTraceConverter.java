package com.agent.training.execution.converter;

import com.agent.training.execution.dto.ExecutionTraceDTO;
import com.agent.training.execution.dto.ExecutionTraceListDTO;
import com.agent.training.execution.entity.ExecutionTrace;
import org.springframework.stereotype.Component;

@Component
public class ExecutionTraceConverter {

    public ExecutionTraceDTO toDTO(ExecutionTrace entity) {
        if (entity == null) return null;
        ExecutionTraceDTO dto = new ExecutionTraceDTO();
        dto.setId(entity.getId());
        dto.setUserId(entity.getUserId());
        dto.setTaskId(entity.getTaskId());
        dto.setWorkflowId(entity.getWorkflowId());
        dto.setRunId(entity.getRunId());
        dto.setExecutionMode(entity.getExecutionMode());
        dto.setStatus(entity.getStatus());
        dto.setDurationMs(entity.getDurationMs());
        dto.setInputs(entity.getInputs());
        dto.setOutputs(entity.getOutputs());
        dto.setParsedLogs(entity.getParsedLogs());
        dto.setCreatedAt(entity.getCreatedAt());
        dto.setBadCaseTag(entity.getBadCaseTag());
        dto.setComparisonGroupId(entity.getComparisonGroupId());
        dto.setConversationId(entity.getConversationId());
        return dto;
    }

    /** 转换为列表 DTO（不包含 inputs、outputs、parsedLogs 等大字段） */
    public ExecutionTraceListDTO toListDTO(ExecutionTrace entity) {
        if (entity == null) return null;
        ExecutionTraceListDTO dto = new ExecutionTraceListDTO();
        dto.setId(entity.getId());
        dto.setUserId(entity.getUserId());
        dto.setTaskId(entity.getTaskId());
        dto.setWorkflowId(entity.getWorkflowId());
        dto.setRunId(entity.getRunId());
        dto.setExecutionMode(entity.getExecutionMode());
        dto.setStatus(entity.getStatus());
        dto.setDurationMs(entity.getDurationMs());
        dto.setCreatedAt(entity.getCreatedAt());
        dto.setFeedback(entity.getFeedback());
        dto.setBadCaseTag(entity.getBadCaseTag());
        dto.setComparisonGroupId(entity.getComparisonGroupId());
        dto.setConversationId(entity.getConversationId());
        return dto;
    }

    public ExecutionTrace toEntity(ExecutionTraceDTO dto) {
        if (dto == null) return null;
        ExecutionTrace trace = new ExecutionTrace();
        trace.setId(dto.getId());
        trace.setUserId(dto.getUserId());
        trace.setTaskId(dto.getTaskId());
        trace.setWorkflowId(dto.getWorkflowId());
        trace.setRunId(dto.getRunId());
        trace.setExecutionMode(dto.getExecutionMode());
        trace.setStatus(dto.getStatus());
        trace.setDurationMs(dto.getDurationMs());
        trace.setInputs(dto.getInputs());
        trace.setOutputs(dto.getOutputs());
        trace.setParsedLogs(dto.getParsedLogs());
        trace.setBadCaseTag(dto.getBadCaseTag());
        trace.setComparisonGroupId(dto.getComparisonGroupId());
        trace.setConversationId(dto.getConversationId());
        return trace;
    }
}
