package com.agent.training.execution.controller;

import com.agent.training.execution.converter.ExecutionTraceConverter;
import com.agent.training.common.auth.RequestIdentity;
import com.agent.training.common.exception.BusinessException;
import com.agent.training.execution.dto.ExecutionTraceDTO;
import com.agent.training.execution.dto.ExecutionSnapshotDTO;
import com.agent.training.execution.service.ExecutionService;
import com.agent.training.execution.service.SnapshotService;
import com.agent.training.execution.client.ExecutionClient;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@Slf4j
@RequiredArgsConstructor
@Tag(name = "执行记录", description = "执行追踪与快照")
public class ExecutionController implements ExecutionClient {

    private final ExecutionService executionService;
    private final ExecutionTraceConverter executionTraceConverter;
    private final SnapshotService snapshotService;

    @Override
    @Operation(summary = "保存执行追踪")
    @PostMapping("/internal/executions/save-trace")
    public ExecutionTraceDTO saveTrace(@RequestBody ExecutionTraceDTO traceDTO) {
        var trace = executionTraceConverter.toEntity(traceDTO);
        var saved = executionService.saveTrace(trace);
        return executionTraceConverter.toDTO(saved);
    }

    @Override
    @Operation(summary = "获取执行追踪")
    @GetMapping({"/api/executions/trace/{id}", "/internal/executions/trace/{id}"})
    public ExecutionTraceDTO getTrace(@PathVariable("id") UUID id) {
        var trace = executionService.getById(id);
        if (trace == null) throw new BusinessException("trace_not_found", "执行记录不存在");
        RequestIdentity.current().requireReadable(trace.getUserId());
        return executionTraceConverter.toDTO(trace);
    }

    @Override
    @Operation(summary = "获取执行快照列表")
    @GetMapping({"/api/executions/snapshots", "/internal/executions/snapshots"})
    public List<ExecutionSnapshotDTO> listSnapshots(@RequestParam("traceId") UUID traceId) {
        getTrace(traceId); // 节点快照继承所属轨迹的访问权限。
        return snapshotService.listByTraceId(traceId);
    }
}
