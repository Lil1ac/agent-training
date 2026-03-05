package com.agent.training.task.controller;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.task.converter.TaskConverter;
import com.agent.training.task.dto.TaskDTO;
import com.agent.training.task.dto.TaskVO;
import com.agent.training.task.entity.TaskRepository;
import com.agent.training.task.model.FromAppTaskRequest;
import com.agent.training.task.service.TaskManageService;
import com.agent.training.task.service.TaskService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/task/manage")
@RequiredArgsConstructor
@Slf4j
public class TaskManageController {

    private final TaskService taskService;
    private final TaskManageService taskManageService;
    private final TaskConverter taskConverter;

    @GetMapping("/list")
    public List<TaskVO> listAll() {
        log.info("获取任务管理列表");
        return taskService.getAllTasks().stream().map(taskConverter::toVO).collect(Collectors.toList());
    }

    @GetMapping("/{id}")
    public TaskVO getById(@PathVariable("id") UUID id) {
        log.info("任务管理获取任务详情: id={}", id);
        TaskRepository task = taskService.getTaskById(id);
        return taskConverter.toVO(task);
    }

    @PostMapping("/from-app")
    public TaskVO createOrGetDraftTaskByApp(@RequestBody FromAppTaskRequest request) {
        if (request == null || request.getDifyAppId() == null || request.getDifyAppId().trim().isEmpty()) {
            throw new BusinessException("bad_request", "difyAppId 不能为空");
        }
        log.info("基于 Dify App 创建/获取草稿任务: difyAppId={}", request.getDifyAppId().trim());
        TaskRepository task = taskManageService.createOrGetDraftByApp(request);
        return taskConverter.toVO(task);
    }

    @PutMapping("/{id}")
    public TaskVO updateTask(@PathVariable("id") UUID id, @RequestBody TaskDTO taskDTO) {
        log.info("任务管理更新任务: id={}", id);
        TaskRepository updated = taskManageService.updateTask(id, taskDTO);
        return taskConverter.toVO(updated);
    }

    @PostMapping("/{id}/pull-answer")
    public TaskVO pullAnswer(@PathVariable("id") UUID id) {
        log.info("拉取任务答案（Dify 实际 graph）: taskId={}", id);
        TaskRepository task = taskManageService.pullAnswer(id);
        return taskConverter.toVO(task);
    }

    @PostMapping("/{id}/publish")
    public TaskVO publish(@PathVariable("id") UUID id) {
        log.info("发布任务: taskId={}", id);
        TaskRepository task = taskManageService.publish(id);
        return taskConverter.toVO(task);
    }

    @PostMapping("/{id}/unpublish")
    public TaskVO unpublish(@PathVariable("id") UUID id) {
        log.info("下架任务: taskId={}", id);
        TaskRepository task = taskManageService.unpublish(id);
        return taskConverter.toVO(task);
    }

    /**
     * 批量更新发布任务的展示顺序（拖拽排序后的顺序）
     * 请求体为任务 ID 数组，顺序即为学生端展示顺序。
     */
    @PutMapping("/order")
    public void updateOrder(@RequestBody List<UUID> taskIdsInOrder) {
        log.info("更新发布顺序: {} 个任务", taskIdsInOrder != null ? taskIdsInOrder.size() : 0);
        taskService.updateSortOrder(taskIdsInOrder != null ? taskIdsInOrder : List.of());
    }
}
