package com.agent.training.task.controller;

import com.agent.training.common.annotation.Audited;
import com.agent.training.common.annotation.RequireAdmin;
import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.model.PageResult;
import com.agent.training.task.converter.TaskConverter;
import com.agent.training.task.dto.TaskDTO;
import com.agent.training.task.dto.TaskVO;
import com.agent.training.task.entity.TaskRepository;
import com.agent.training.task.service.TaskManageService;
import com.agent.training.task.service.TaskService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin/tasks")
@RequireAdmin
@RequiredArgsConstructor
public class AdminTaskController {

    private final TaskService taskService;
    private final TaskManageService taskManageService;
    private final TaskConverter taskConverter;

    @GetMapping
    public PageResult<TaskVO> listTasks(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String keyword) {
        return taskService.getTaskPage(page, size, keyword).map(this::toSafeVO);
    }

    @GetMapping("/{id}")
    public TaskVO getTask(@PathVariable("id") UUID id) {
        return toSafeVO(taskService.getTaskById(id));
    }

    @Audited(action = "admin_create_task", summary = "管理员创建任务")
    @PostMapping
    public TaskVO createTask(@RequestBody TaskDTO dto) {
        TaskRepository entity = taskConverter.toEntity(dto);
        if (entity == null || entity.getName() == null || entity.getName().isBlank()) {
            throw new BusinessException("bad_request", "任务名称不能为空");
        }
        if (entity.getPublishStatus() == null || entity.getPublishStatus().isBlank()) {
            entity.setPublishStatus("DRAFT");
        }
        return toSafeVO(taskService.createTask(entity));
    }

    @Audited(action = "admin_update_task", targetIdParam = "id", summary = "管理员更新任务")
    @PatchMapping("/{id}")
    public TaskVO updateTask(@PathVariable("id") UUID id, @RequestBody TaskDTO dto) {
        TaskRepository existing = taskService.getTaskById(id);
        if (existing == null) {
            throw new BusinessException("not_found", "任务不存在");
        }
        return toSafeVO(taskManageService.updateTask(id, dto));
    }

    @Audited(action = "assign_task_runtime_monitor", targetIdParam = "id", summary = "设置任务实时监控教师")
    @PutMapping("/{id}/runtime-monitor-teacher")
    public void assignRuntimeMonitorTeacher(@PathVariable("id") UUID id, @RequestBody RuntimeMonitorTeacher request) {
        if (!taskService.assignRuntimeMonitorTeacher(id, request.teacherId())) {
            throw new BusinessException("task_not_found", "任务不存在");
        }
    }

    public record RuntimeMonitorTeacher(UUID teacherId) {}

    @Audited(action = "admin_delete_task", targetIdParam = "id", summary = "管理员软删除任务")
    @DeleteMapping("/{id}")
    public void deleteTask(@PathVariable("id") UUID id) {
        taskService.deleteTask(id);
    }

    @Audited(action = "admin_batch_delete_task", summary = "管理员批量删除任务")
    @PostMapping("/batch-delete")
    public void batchDeleteTasks(@RequestBody List<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        for (UUID id : ids) {
            taskService.deleteTask(id);
        }
    }

    private TaskVO toSafeVO(TaskRepository entity) {
        return taskConverter.toVO(entity);
    }
}
