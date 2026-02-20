package com.agent.training.execution.controller;

import com.agent.training.execution.entity.ExecutionTrace;
import com.agent.training.execution.service.ExecutionService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/execution-trace")
public class ExecutionTraceController {

    @Autowired
    private ExecutionService executionService;

    @GetMapping("/list")
    public List<ExecutionTrace> getExecutionTraceList() {
        return executionService.list();
    }

    @GetMapping("/{id}")
    public ExecutionTrace getExecutionTraceById(@PathVariable UUID id) {
        return executionService.getById(id);
    }
}
