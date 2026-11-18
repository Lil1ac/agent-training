package com.agent.training.task.controller;

import com.agent.training.common.auth.RequestIdentity;
import com.agent.training.task.dto.TaskDTO;
import com.agent.training.task.dto.TaskListDTO;
import com.agent.training.task.converter.TaskConverter;
import com.agent.training.task.entity.TaskRepository;
import com.agent.training.task.service.TaskService;
import com.agent.training.task.service.StudentSnapshotCache;
import com.agent.training.common.exception.BusinessException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;


import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * 任务管理控制器
 */
@Tag(name = "学生任务", description = "学生端获取任务列表")
@RestController
@RequestMapping("/api/task")
@Slf4j
public class TaskController {

    @Autowired
    private TaskService taskService;

    @Autowired
    private TaskConverter taskConverter;

    @Autowired
    private com.agent.training.task.service.TaskPublicationService publications;

    @Autowired
    private StudentSnapshotCache studentSnapshots;

    /**
     * 获取任务列表
     */
    @Operation(summary = "获取学生任务列表")
    @GetMapping("/list")
    public List<TaskListDTO> getTaskList() {
        log.info("获取学生可见任务列表");
        return publications.effective(taskService.getPublishedTaskList(), true)
                .stream()
                .map(taskConverter::toListDTO)
                .collect(Collectors.toList());
    }

    /**
     * 根据 ID 获取任务；学生只能访问已发布任务，内部服务使用独立的只读入口。
     */
    @Operation(summary = "根据ID获取任务")
    @GetMapping("/{id}")
    public TaskDTO getTaskById(@PathVariable("id") UUID id) {
        log.info("根据ID获取任务: id={}", id);
        TaskRepository task = taskService.getTaskById(id);
        if (task == null) {
            throw new BusinessException("not_found", "任务不存在");
        }
        if (!RequestIdentity.current().isTeacher() && !"PUBLISHED".equals(task.getPublishStatus())) {
            throw new BusinessException(403, "任务尚未发布");
        }
        if (RequestIdentity.current().isTeacher()) return publications.effective(task);
        return studentSnapshots.read(task, () -> publications.effective(task));
    }

    @PostMapping("/batch")
    public List<TaskDTO> getTasksByIds(@RequestBody List<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        var tasks = taskService.getTasksByIds(ids);
        if (RequestIdentity.current().isTeacher()) return publications.effective(tasks, false);
        return publications.effective(tasks.stream().filter(task -> "PUBLISHED".equals(task.getPublishStatus())).toList(), false)
                .stream().map(StudentSnapshotCache::studentView).toList();
    }
}
