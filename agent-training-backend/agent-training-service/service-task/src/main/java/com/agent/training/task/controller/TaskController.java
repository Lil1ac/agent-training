package com.agent.training.task.controller;

import com.agent.training.task.client.TaskClient;
import com.agent.training.task.dto.TaskDTO;
import com.agent.training.task.dto.TaskListDTO;
import com.agent.training.task.converter.TaskConverter;
import com.agent.training.task.entity.TaskRepository;
import com.agent.training.task.service.TaskService;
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
public class TaskController implements TaskClient {

    @Autowired
    private TaskService taskService;

    @Autowired
    private TaskConverter taskConverter;

    /**
     * 获取任务列表
     */
    @Override
    @Operation(summary = "获取学生任务列表")
    @GetMapping("/list")
    public List<TaskListDTO> getTaskList() {
        log.info("获取学生可见任务列表");
        return taskService.getPublishedTaskList()
                .stream()
                .map(taskConverter::toListDTO)
                .collect(Collectors.toList());
    }

    /**
     * 根据ID获取任务。内部服务（知识库列表、执行等）需按 id 查任务取 difyApiKey，故不要求已发布。
     */
    @Override
    @Operation(summary = "根据ID获取任务")
    @GetMapping("/{id}")
    public TaskDTO getTaskById(@PathVariable("id") UUID id) {
        log.info("根据ID获取任务: id={}", id);
        TaskRepository task = taskService.getTaskById(id);
        if (task == null) {
            throw new BusinessException("not_found", "任务不存在");
        }
        return taskConverter.toDTO(task);
    }

    @Override
    @PostMapping("/batch")
    public List<TaskDTO> getTasksByIds(@RequestBody List<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return taskService.getTasksByIds(ids)
                .stream()
                .map(taskConverter::toDTO)
                .collect(Collectors.toList());
    }

    /**
     * 创建任务
     */
    @Override
    @PostMapping("/create")
    public TaskDTO createTask(@RequestBody TaskDTO taskDTO) {
        log.info("创建任务: name={}", taskDTO.getName());
        TaskRepository task = taskConverter.toEntity(taskDTO);
        TaskRepository createdTask = taskService.createTask(task);
        return taskConverter.toDTO(createdTask);
    }

    /**
     * 更新任务
     */
    @Override
    @PutMapping("/{id}")
    public TaskDTO updateTask(@PathVariable("id") UUID id, @RequestBody TaskDTO taskDTO) {
        log.info("更新任务: id={}", id);
        TaskRepository task = taskConverter.toEntity(taskDTO);
        TaskRepository updatedTask = taskService.updateTask(id, task);
        return taskConverter.toDTO(updatedTask);
    }

    /**
     * 删除任务
     */
    @Override
    @DeleteMapping("/{id}")
    public Boolean deleteTask(@PathVariable("id") UUID id) {
        log.info("删除任务: id={}", id);
        return taskService.deleteTask(id);
    }
}
