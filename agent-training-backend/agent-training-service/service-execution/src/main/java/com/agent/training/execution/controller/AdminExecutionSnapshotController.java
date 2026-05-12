package com.agent.training.execution.controller;

import com.agent.training.common.annotation.RequireAdmin;
import com.agent.training.common.model.PageResult;
import com.agent.training.execution.entity.ExecutionSnapshot;
import com.agent.training.execution.mapper.ExecutionSnapshotMapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/admin/execution-snapshots")
@RequireAdmin
@RequiredArgsConstructor
public class AdminExecutionSnapshotController {

    private final ExecutionSnapshotMapper mapper;

    @GetMapping
    public PageResult<ExecutionSnapshot> list(
            @RequestParam(required = false) UUID executionTraceId,
            @RequestParam(required = false) UUID userId,
            @RequestParam(required = false) UUID taskId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        int safePage = Math.max(1, page);
        int safeSize = Math.max(1, Math.min(size, 100));
        QueryWrapper<ExecutionSnapshot> q = new QueryWrapper<>();
        if (executionTraceId != null) q.eq("execution_trace_id", executionTraceId);
        if (userId != null) q.eq("user_id", userId);
        if (taskId != null) q.eq("task_id", taskId);
        q.orderByDesc("created_at");
        Page<ExecutionSnapshot> result = mapper.selectPage(new Page<>(safePage, safeSize), q);
        return new PageResult<>(result.getRecords(), result.getTotal(), safePage, safeSize);
    }

    @GetMapping("/{id}")
    public ExecutionSnapshot get(@PathVariable("id") UUID id) {
        return mapper.selectById(id);
    }
}
