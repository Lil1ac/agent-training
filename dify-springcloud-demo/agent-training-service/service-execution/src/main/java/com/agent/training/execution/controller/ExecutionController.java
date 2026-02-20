package com.agent.training.execution.controller;

import com.agent.training.execution.client.ExecutionClient;
import com.agent.training.execution.entity.ExecutionTrace;
import com.agent.training.execution.dto.ExecutionTraceDTO;
import com.agent.training.execution.service.ExecutionService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Execution 服务控制器实现
 * 实现 ExecutionClient 接口，确保与 API 定义一致
 */
@RestController
@RequestMapping("/api/executions")
@Slf4j
public class ExecutionController implements ExecutionClient {

    @Autowired
    private ExecutionService executionService;

    @Override
    @PostMapping("/save-trace")
    public ExecutionTraceDTO saveTrace(@RequestBody ExecutionTraceDTO traceDTO) {
        // 手动转换 DTO -> Entity，避免 MapStruct 问题
        ExecutionTrace trace = new ExecutionTrace();
        if (traceDTO != null) {
            trace.setId(traceDTO.getId());
            trace.setUserId(traceDTO.getUserId());
            trace.setTaskId(traceDTO.getTaskId());
            trace.setWorkflowId(traceDTO.getWorkflowId());
            trace.setStandardStateId(traceDTO.getStandardStateId());
            trace.setRunId(traceDTO.getRunId());
            trace.setExecutionMode(traceDTO.getExecutionMode());
            trace.setStatus(traceDTO.getStatus());
            trace.setDurationMs(traceDTO.getDurationMs());
            trace.setInputs(traceDTO.getInputs());
            trace.setOutputs(traceDTO.getOutputs());
            trace.setParsedLogs(traceDTO.getParsedLogs());
        }
        
        ExecutionTrace saved = executionService.saveTrace(trace);
        
        // 手动转换 Entity -> DTO
        return toDTO(saved);
    }

    @Override
    @GetMapping("/trace/{id}")
    public ExecutionTraceDTO getTrace(@PathVariable("id") UUID id) {
        ExecutionTrace trace = executionService.getById(id);
        return toDTO(trace);
    }
    
    private ExecutionTraceDTO toDTO(ExecutionTrace entity) {
        if (entity == null) return null;
        ExecutionTraceDTO dto = new ExecutionTraceDTO();
        dto.setId(entity.getId());
        dto.setUserId(entity.getUserId());
        dto.setTaskId(entity.getTaskId());
        dto.setWorkflowId(entity.getWorkflowId());
        dto.setStandardStateId(entity.getStandardStateId());
        dto.setRunId(entity.getRunId());
        dto.setExecutionMode(entity.getExecutionMode());
        dto.setStatus(entity.getStatus());
        dto.setDurationMs(entity.getDurationMs());
        dto.setInputs(entity.getInputs());
        dto.setOutputs(entity.getOutputs());
        dto.setParsedLogs(entity.getParsedLogs());
        dto.setCreatedAt(entity.getCreatedAt());
        return dto;
    }
}
