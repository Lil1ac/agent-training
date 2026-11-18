package com.agent.training.task.controller;

import com.agent.training.common.annotation.Audited;
import com.agent.training.common.auth.RequestIdentity;
import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.model.PageResult;
import com.agent.training.task.converter.TaskConverter;
import com.agent.training.task.dto.TaskDTO;
import com.agent.training.task.dto.TaskVO;
import com.agent.training.task.entity.TaskRepository;
import com.agent.training.task.model.FromAppTaskRequest;
import com.agent.training.task.model.FromGraphTaskRequest;
import com.agent.training.task.service.TaskConfigExamples;
import com.agent.training.task.service.TaskConfigImportService;
import com.agent.training.task.service.TaskManageService;
import com.agent.training.task.service.TaskService;
import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@com.agent.training.common.annotation.RequireTeacher
@RestController
@RequestMapping("/api/task/manage")
@RequiredArgsConstructor
@Slf4j
@Tag(name = "任务管理", description = "教师端任务CRUD")
public class TaskManageController {

    private final TaskService taskService;
    private final TaskManageService taskManageService;
    private final TaskConverter taskConverter;
    private final TaskConfigImportService taskConfigs;
    private final TaskConfigExamples taskConfigExamples;

    @Operation(summary = "获取所有任务")
    @GetMapping("/list")
    public List<TaskVO> listAll() {
        log.info("获取任务管理列表");
        return taskService.getAllTasks().stream().map(taskConverter::toVO).collect(Collectors.toList());
    }

    @Operation(summary = "分页获取任务列表")
    @GetMapping("/list-page")
    public PageResult<TaskVO> listPage(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int pageSize,
            @RequestParam(required = false) String keyword) {
        log.info("分页获取任务列表: page={}, pageSize={}, keyword={}", page, pageSize, keyword);
        return taskService.getTaskPage(page, pageSize, keyword).map(taskConverter::toVO);
    }

    @Audited(action = "delete_task", targetIdParam = "id", summary = "删除任务")
    @Operation(summary = "删除任务")
    @DeleteMapping("/{id}")
    public void deleteTask(@PathVariable("id") UUID id) {
        log.info("删除任务: id={}", id);
        taskService.deleteTask(id);
    }

    @Operation(summary = "获取任务详情")
    @GetMapping("/{id}")
    public TaskVO getById(@PathVariable("id") UUID id) {
        log.info("任务管理获取任务详情: id={}", id);
        TaskRepository task = taskService.getTaskById(id);
        return taskConverter.toVO(task);
    }

    @Audited(action = "task_from_app", summary = "从应用创建/获取草稿任务")
    @Operation(summary = "从应用创建/获取草稿任务")
    @PostMapping("/from-app")
    public TaskVO createOrGetDraftTaskByApp(@RequestBody FromAppTaskRequest request) {
        if (request == null || request.getDifyAppId() == null || request.getDifyAppId().trim().isEmpty()) {
            throw new BusinessException("bad_request", "difyAppId 不能为空");
        }
        log.info("基于 Dify App 创建/获取草稿任务: difyAppId={}", request.getDifyAppId().trim());
        TaskRepository task = taskManageService.createOrGetDraftByApp(request, RequestIdentity.current().self(null));
        return taskConverter.toVO(task);
    }

    @Audited(action = "task_from_graph", summary = "从工作流图创建教学任务")
    @Operation(summary = "从工作流图创建教学任务")
    @PostMapping("/from-graph")
    public TaskVO createDraftTaskFromGraph(@RequestBody FromGraphTaskRequest request) {
        if (request.name() == null || request.name().isBlank() || request.name().trim().length() > 255) {
            throw new BusinessException("bad_request", "任务名称长度应为 1 到 255 个字符");
        }
        if (!"workflow".equals(request.mode()) && !"advanced-chat".equals(request.mode())) {
            throw new BusinessException("bad_request", "请选择普通工作流或聊天工作流");
        }
        Map<String, Object> graph = request.graph();
        if (graph == null || !(graph.get("nodes") instanceof List<?> nodes) || nodes.isEmpty()
                || !(graph.get("edges") instanceof List<?>)) {
            throw new BusinessException("bad_request", "工作流需要包含节点和连线");
        }
        TaskDTO draft = new TaskDTO();
        draft.setName(request.name().trim());
        draft.setDifyAppMode(request.mode());
        draft.setTaskType("流程编排");
        draft.setPublishStatus("DRAFT");
        draft.setTemplateGraph(Map.of("graph", graph));
        TaskRepository task = taskConverter.toEntity(draft);
        task.setRuntimeMonitorTeacherId(RequestIdentity.current().self(null));
        return taskConverter.toVO(taskService.createTask(task));
    }

    @Operation(summary = "获取会议纪要任务配置示例")
    @GetMapping("/config/examples/meeting-notes")
    public JsonNode meetingNotesExample() {
        return taskConfigExamples.meetingNotes();
    }

    @Operation(summary = "预览任务配置")
    @PostMapping("/config/preview")
    public TaskConfigImportService.Preview previewTaskConfig(@RequestBody JsonNode request) {
        return taskConfigs.preview(request);
    }

    @Audited(action = "task_from_config", summary = "从任务配置创建草稿")
    @Operation(summary = "从任务配置创建草稿")
    @PostMapping("/config")
    public TaskVO createDraftTaskFromConfig(@RequestBody JsonNode request) {
        return taskConverter.toVO(taskConfigs.create(request, RequestIdentity.current().self(null)));
    }

    @Audited(action = "update_task", targetIdParam = "id", summary = "更新任务")
    @Operation(summary = "更新任务")
    @PutMapping("/{id}")
    public TaskVO updateTask(@PathVariable("id") UUID id, @RequestBody TaskDTO taskDTO) {
        log.info("任务管理更新任务: id={}", id);
        TaskRepository updated = taskManageService.updateTask(id, taskDTO);
        return taskConverter.toVO(updated);
    }

    @Audited(action = "pull_task_answer", targetIdParam = "id", summary = "拉取任务答案")
    @Operation(summary = "拉取任务答案")
    @PostMapping("/{id}/pull-answer")
    public TaskVO pullAnswer(@PathVariable("id") UUID id) {
        log.info("拉取任务答案（Dify 实际 graph）: taskId={}", id);
        TaskRepository task = taskManageService.pullAnswer(id);
        return taskConverter.toVO(task);
    }

    @Audited(action = "publish_task", targetIdParam = "id", summary = "发布任务")
    @Operation(summary = "发布任务")
    @PostMapping("/{id}/publish")
    public TaskVO publish(@PathVariable("id") UUID id) {
        log.info("发布任务: taskId={}", id);
        TaskRepository task = taskManageService.publish(id);
        return taskConverter.toVO(task);
    }

    @Audited(action = "unpublish_task", targetIdParam = "id", summary = "下架任务")
    @Operation(summary = "下架任务")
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
    @Audited(action = "update_task_order", summary = "更新任务展示顺序")
    @Operation(summary = "更新任务展示顺序")
    @PutMapping("/order")
    public void updateOrder(@RequestBody List<UUID> taskIdsInOrder) {
        log.info("更新发布顺序: {} 个任务", taskIdsInOrder != null ? taskIdsInOrder.size() : 0);
        taskService.updateSortOrder(taskIdsInOrder != null ? taskIdsInOrder : List.of());
    }
}
