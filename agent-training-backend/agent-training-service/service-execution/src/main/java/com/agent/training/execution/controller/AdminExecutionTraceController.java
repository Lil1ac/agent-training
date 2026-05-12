package com.agent.training.execution.controller;

import com.agent.training.common.annotation.Audited;
import com.agent.training.common.annotation.RequireAdmin;
import com.agent.training.common.model.PageResult;
import com.agent.training.execution.entity.ExecutionSnapshot;
import com.agent.training.execution.entity.ExecutionTrace;
import com.agent.training.execution.mapper.ExecutionSnapshotMapper;
import com.agent.training.execution.service.ExecutionService;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin/execution-traces")
@RequireAdmin
@RequiredArgsConstructor
public class AdminExecutionTraceController {

    private final ExecutionService executionService;
    private final ExecutionSnapshotMapper snapshotMapper;

    @GetMapping
    public PageResult<ExecutionTrace> list(
            @RequestParam(required = false) UUID userId,
            @RequestParam(required = false) UUID taskId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String executionMode,
            @RequestParam(required = false) String feedback,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        int safePage = Math.max(1, page);
        int safeSize = Math.max(1, Math.min(size, 100));
        QueryWrapper<ExecutionTrace> q = new QueryWrapper<>();
        q.eq("deleted", 0);
        if (userId != null) q.eq("user_id", userId);
        if (taskId != null) q.eq("task_id", taskId);
        if (status != null && !status.isBlank()) q.eq("status", status.trim());
        if (executionMode != null && !executionMode.isBlank()) q.eq("execution_mode", executionMode.trim());
        if (feedback != null && !feedback.isBlank()) q.eq("feedback", feedback.trim());
        q.orderByDesc("created_at");
        Page<ExecutionTrace> result = executionService.page(new Page<>(safePage, safeSize), q);
        return new PageResult<>(result.getRecords(), result.getTotal(), safePage, safeSize);
    }

    @GetMapping("/{id}")
    public ExecutionTrace get(@PathVariable("id") UUID id) {
        return executionService.getById(id);
    }

    @Audited(action = "admin_create_execution_trace", summary = "管理员创建执行轨迹")
    @PostMapping
    public ExecutionTrace create(@RequestBody ExecutionTrace body) {
        executionService.save(body);
        return body;
    }

    @Audited(action = "admin_update_execution_trace", targetIdParam = "id", summary = "管理员更新执行轨迹")
    @PatchMapping("/{id}")
    public ExecutionTrace update(@PathVariable("id") UUID id, @RequestBody ExecutionTrace body) {
        body.setId(id);
        executionService.updateById(body);
        return executionService.getById(id);
    }

    @Audited(action = "admin_delete_execution_trace", targetIdParam = "id", summary = "管理员软删除执行轨迹")
    @DeleteMapping("/{id}")
    public void delete(@PathVariable("id") UUID id) {
        deleteSnapshots(List.of(id));
        executionService.removeById(id);
    }

    @Audited(action = "admin_batch_delete_execution_trace", summary = "管理员批量删除执行轨迹")
    @PostMapping("/batch-delete")
    public void batchDelete(@RequestBody List<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        deleteSnapshots(ids);
        executionService.remove(new QueryWrapper<ExecutionTrace>().in("id", ids));
    }

    private void deleteSnapshots(List<UUID> traceIds) {
        snapshotMapper.delete(new QueryWrapper<ExecutionSnapshot>().in("execution_trace_id", traceIds));
    }
}
