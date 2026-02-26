package com.agent.training.execution.controller;

import com.agent.training.execution.converter.ExecutionTraceConverter;
import com.agent.training.execution.dto.ExecutionTraceDTO;
import com.agent.training.execution.service.ExecutionService;
import com.agent.training.execution.client.ExecutionClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/executions")
@Slf4j
@RequiredArgsConstructor
public class ExecutionController implements ExecutionClient {

    private final ExecutionService executionService;
    private final ExecutionTraceConverter executionTraceConverter;

    @Override
    @PostMapping("/save-trace")
    public ExecutionTraceDTO saveTrace(@RequestBody ExecutionTraceDTO traceDTO) {
        var trace = executionTraceConverter.toEntity(traceDTO);
        var saved = executionService.saveTrace(trace);
        return executionTraceConverter.toDTO(saved);
    }

    @Override
    @GetMapping("/trace/{id}")
    public ExecutionTraceDTO getTrace(@PathVariable("id") UUID id) {
        var trace = executionService.getById(id);
        return executionTraceConverter.toDTO(trace);
    }
}
