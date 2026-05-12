package com.agent.training.lab.admin.controller;

import com.agent.training.common.annotation.Audited;
import com.agent.training.common.annotation.RequireAdmin;
import com.agent.training.common.model.PageResult;
import com.agent.training.lab.pool.dto.PoolAuditRecord;
import com.agent.training.lab.pool.entity.WorkflowAppPool;
import com.agent.training.lab.pool.mapper.WorkflowAppPoolMapper;
import com.agent.training.lab.pool.service.WorkflowAppPoolService;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin/workflow-app-pool")
@RequireAdmin
@RequiredArgsConstructor
public class AdminWorkflowAppPoolController {

    private final WorkflowAppPoolMapper mapper;
    private final WorkflowAppPoolService poolService;

    @GetMapping
    public PageResult<WorkflowAppPool> list(
            @RequestParam(required = false) String appMode,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        int safePage = Math.max(1, page);
        int safeSize = Math.max(1, Math.min(size, 100));
        QueryWrapper<WorkflowAppPool> q = new QueryWrapper<>();
        q.eq("deleted", 0);
        if (appMode != null && !appMode.isBlank()) q.eq("app_mode", appMode.trim());
        if (status != null && !status.isBlank()) q.eq("status", status.trim());
        if (keyword != null && !keyword.isBlank()) q.like("app_id", keyword.trim());
        q.orderByDesc("updated_at");
        Page<WorkflowAppPool> result = mapper.selectPage(new Page<>(safePage, safeSize), q);
        return new PageResult<>(result.getRecords(), result.getTotal(), safePage, safeSize);
    }

    @GetMapping("/{id}")
    public WorkflowAppPool get(@PathVariable("id") UUID id) {
        return mapper.selectById(id);
    }

    @Audited(action = "admin_create_workflow_app_pool", summary = "管理员创建 App 池槽位")
    @PostMapping
    public WorkflowAppPool create(@RequestBody WorkflowAppPool body) {
        if (body.getAppMode() == null || body.getAppMode().isBlank()) {
            body.setAppMode(WorkflowAppPool.APP_MODE_WORKFLOW);
        }
        if (body.getStatus() == null || body.getStatus().isBlank()) {
            body.setStatus(WorkflowAppPool.STATUS_IDLE);
        }
        mapper.insert(body);
        return body;
    }

    @Audited(action = "admin_update_workflow_app_pool", targetIdParam = "id", summary = "管理员更新 App 池槽位")
    @PatchMapping("/{id}")
    public WorkflowAppPool update(@PathVariable("id") UUID id, @RequestBody WorkflowAppPool body) {
        body.setId(id);
        mapper.updateById(body);
        return mapper.selectById(id);
    }

    @Audited(action = "admin_delete_workflow_app_pool", targetIdParam = "id", summary = "管理员软删除 App 池槽位")
    @DeleteMapping("/{id}")
    public void delete(@PathVariable("id") UUID id) {
        mapper.deleteById(id);
    }

    @Audited(action = "admin_batch_delete_workflow_app_pool", summary = "管理员批量删除 App 池槽位")
    @PostMapping("/batch-delete")
    public void batchDelete(@RequestBody List<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        mapper.delete(new QueryWrapper<WorkflowAppPool>().in("id", ids));
    }

    @GetMapping("/audits")
    public List<PoolAuditRecord> audits(@RequestParam(defaultValue = "50") int limit) {
        return poolService.listRecentAudits(limit);
    }
}
