package com.agent.training.lab.admin.controller;

import com.agent.training.common.annotation.Audited;
import com.agent.training.common.annotation.RequireAdmin;
import com.agent.training.common.model.PageResult;
import com.agent.training.lab.common.progress.entity.StudentTaskProgress;
import com.agent.training.lab.common.progress.mapper.StudentTaskProgressMapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin/student-workflows")
@RequireAdmin
@RequiredArgsConstructor
public class AdminStudentWorkflowController {

    private final StudentTaskProgressMapper mapper;

    @GetMapping
    public PageResult<StudentTaskProgress> list(
            @RequestParam(required = false) UUID userId,
            @RequestParam(required = false) UUID taskId,
            @RequestParam(required = false) String mode,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        int safePage = Math.max(1, page);
        int safeSize = Math.max(1, Math.min(size, 100));
        QueryWrapper<StudentTaskProgress> q = new QueryWrapper<>();
        q.eq("deleted", 0);
        if (userId != null) q.eq("user_id", userId);
        if (taskId != null) q.eq("task_id", taskId);
        if (mode != null && !mode.isBlank()) q.eq("mode", mode.trim());
        if (status != null && !status.isBlank()) q.eq("status", status.trim());
        if (keyword != null && !keyword.isBlank()) q.like("name", keyword.trim());
        q.orderByDesc("updated_at");
        Page<StudentTaskProgress> result = mapper.selectPage(new Page<>(safePage, safeSize), q);
        return new PageResult<>(result.getRecords(), result.getTotal(), safePage, safeSize);
    }

    @GetMapping("/{id}")
    public StudentTaskProgress get(@PathVariable("id") UUID id) {
        return mapper.selectById(id);
    }

    @Audited(action = "admin_create_student_workflow", summary = "管理员创建学生工作流")
    @PostMapping
    public StudentTaskProgress create(@RequestBody StudentTaskProgress body) {
        mapper.insert(body);
        return body;
    }

    @Audited(action = "admin_update_student_workflow", targetIdParam = "id", summary = "管理员更新学生工作流")
    @PatchMapping("/{id}")
    public StudentTaskProgress update(@PathVariable("id") UUID id, @RequestBody StudentTaskProgress body) {
        body.setId(id);
        mapper.updateById(body);
        return mapper.selectById(id);
    }

    @Audited(action = "admin_delete_student_workflow", targetIdParam = "id", summary = "管理员软删除学生工作流")
    @DeleteMapping("/{id}")
    public void delete(@PathVariable("id") UUID id) {
        mapper.deleteById(id);
    }

    @Audited(action = "admin_batch_delete_student_workflow", summary = "管理员批量删除学生工作流")
    @PostMapping("/batch-delete")
    public void batchDelete(@RequestBody List<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        mapper.delete(new QueryWrapper<StudentTaskProgress>().in("id", ids));
    }
}
