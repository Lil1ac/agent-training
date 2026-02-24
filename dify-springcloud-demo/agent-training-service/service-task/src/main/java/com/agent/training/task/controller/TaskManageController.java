package com.agent.training.task.controller;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.exception.DifyException;
import com.agent.training.task.converter.TaskConverter;
import com.agent.training.task.dto.TaskDTO;
import com.agent.training.task.entity.TaskRepository;
import com.agent.training.task.model.FromAppTaskRequest;
import com.agent.training.task.service.DifyAppService;
import com.agent.training.task.service.TaskService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.dify.infra.app.workflow.appinfo.manager.DifyAppInfoManager;
import com.dify.infra.console.client.DifyWorkflowClient;
import com.dify.infra.console.model.DifyApp;
import com.dify.infra.console.model.DifyWorkflowDraft;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/task/manage")
@RequiredArgsConstructor
@Slf4j
public class TaskManageController {
    private final TaskService taskService;
    private final TaskConverter taskConverter;
    private final DifyAppService difyAppService;
    private final DifyWorkflowClient difyWorkflowClient;
    private final ObjectMapper objectMapper;
    private final DifyAppInfoManager difyAppInfoManager;

    @GetMapping("/list")
    public List<TaskDTO> listAll() {
        log.info("获取任务管理列表");
        return taskService.getAllTasks().stream().map(taskConverter::toDTO).collect(Collectors.toList());
    }

    @GetMapping("/{id}")
    public TaskDTO getById(@PathVariable("id") UUID id) {
        log.info("任务管理获取任务详情: id={}", id);
        return taskConverter.toDTO(taskService.getTaskById(id));
    }

    @PostMapping("/from-app")
    public TaskDTO createOrGetDraftTaskByApp(@RequestBody FromAppTaskRequest request) {
        if (request == null || request.getDifyAppId() == null || request.getDifyAppId().trim().isEmpty()) {
            throw new BusinessException("bad_request", "difyAppId 不能为空");
        }

        String difyAppId = request.getDifyAppId().trim();
        log.info("基于 Dify App 创建/获取草稿任务: difyAppId={}", difyAppId);

        TaskRepository existing = taskService.getOne(new LambdaQueryWrapper<TaskRepository>()
                .eq(TaskRepository::getDifyAppId, difyAppId)
                .eq(TaskRepository::getPublishStatus, "DRAFT"));
        if (existing != null) {
            return taskConverter.toDTO(existing);
        }
        TaskRepository existingAny = taskService.getOne(new LambdaQueryWrapper<TaskRepository>()
                .eq(TaskRepository::getDifyAppId, difyAppId)
                .orderByDesc(TaskRepository::getUpdatedAt)
                .last("LIMIT 1"));
        if (existingAny != null) {
            return taskConverter.toDTO(existingAny);
        }

        DifyApp app = null;
        try {
            List<DifyApp> apps = difyAppService.getAppList();
            app = apps.stream().filter(a -> difyAppId.equals(a.getId())).findFirst().orElse(null);
        } catch (Exception e) {
            log.warn("获取 Dify App 列表失败，将仅使用 difyAppId 创建任务: {}", e.getMessage());
        }

        TaskRepository task = new TaskRepository();
        task.setPublishStatus("DRAFT");
        task.setDifyAppId(difyAppId);
        if (app != null) {
            task.setName(app.getName());
            task.setDifyAppName(app.getName());
            task.setDifyAppMode(app.getMode());
            task.setTaskType("流程编排");
        } else {
            task.setName("未命名任务");
            task.setTaskType("流程编排");
        }

        taskService.createTask(task);
        return taskConverter.toDTO(task);
    }

    @PutMapping("/{id}")
    public TaskDTO updateTask(@PathVariable("id") UUID id, @RequestBody TaskDTO taskDTO) {
        log.info("任务管理更新任务: id={}", id);
        TaskRepository entity = taskConverter.toEntity(taskDTO);
        TaskRepository updated = taskService.updateTask(id, entity);
        return taskConverter.toDTO(updated);
    }

    @PostMapping("/{id}/pull-answer")
    public TaskDTO pullAnswer(@PathVariable("id") UUID id) {
        log.info("拉取任务答案（Dify 实际 graph）: taskId={}", id);
        TaskRepository task = taskService.getTaskById(id);
        if (task == null) {
            throw new BusinessException("not_found", "任务不存在");
        }
        if (task.getDifyAppId() == null || task.getDifyAppId().trim().isEmpty()) {
            throw new BusinessException("bad_request", "任务未绑定 dify_app_id");
        }

        DifyWorkflowDraft draft;
        try {
            draft = difyWorkflowClient.getWorkflowDraft(task.getDifyAppId());
        } catch (Exception e) {
            log.error("拉取 Dify 工作流草稿失败", e);
            throw new DifyException("api_call_failed", "拉取 Dify 工作流草稿失败: " + e.getMessage());
        }

        Map<String, Object> difyGraph = new HashMap<>();
        difyGraph.put("graph", draft.getGraph());
        difyGraph.put("features", draft.getFeatures());
        difyGraph.put("hash", draft.getHash());

        try {
            task.setDifyGraph(objectMapper.writeValueAsString(difyGraph));
        } catch (Exception e) {
            log.error("序列化答案失败", e);
            throw new BusinessException("bad_request", "序列化答案失败: " + e.getMessage());
        }
        task.setDifyGraphUpdatedAt(OffsetDateTime.now());
        taskService.updateById(task);

        return taskConverter.toDTO(taskService.getTaskById(id));
    }

    @PostMapping("/{id}/publish")
    public TaskDTO publish(@PathVariable("id") UUID id) {
        log.info("发布任务: taskId={}", id);
        TaskRepository task = taskService.getTaskById(id);
        if (task == null) {
            throw new BusinessException("not_found", "任务不存在");
        }
        if (task.getDifyApiKey() == null || task.getDifyApiKey().trim().isEmpty()) {
            throw new BusinessException("bad_request", "请先配置 dify_api_key（发布态 App API Key）");
        }
        if (!graphDataHasGraph(task.getTemplateGraph())) {
            throw new BusinessException("bad_request", "请先配置 templateGraph（模板 DSL），且必须包含 graph");
        }

        try {
            difyAppInfoManager.getParameters(task.getDifyApiKey().trim()).block();
        } catch (Exception e) {
            log.error("校验 dify_api_key 失败", e);
            throw new BusinessException("bad_request", "dify_api_key 校验失败，请确认 Key 正确且可访问: " + e.getMessage());
        }

        task.setPublishStatus("PUBLISHED");
        task.setPublishedAt(OffsetDateTime.now());
        taskService.updateById(task);
        return taskConverter.toDTO(taskService.getTaskById(id));
    }

    @PostMapping("/{id}/unpublish")
    public TaskDTO unpublish(@PathVariable("id") UUID id) {
        log.info("下架任务: taskId={}", id);
        TaskRepository task = taskService.getTaskById(id);
        if (task == null) {
            throw new BusinessException("not_found", "任务不存在");
        }
        task.setPublishStatus("DRAFT");
        taskService.updateById(task);
        return taskConverter.toDTO(taskService.getTaskById(id));
    }

    private boolean graphDataHasGraph(String graphDataJson) {
        if (graphDataJson == null || graphDataJson.trim().isEmpty()) return false;
        try {
            Map<?, ?> root = objectMapper.readValue(graphDataJson, Map.class);
            if (root.containsKey("graph")) return true;
            Object workflow = root.get("workflow");
            if (workflow instanceof Map<?, ?> workflowMap) {
                return workflowMap.containsKey("graph");
            }
            return false;
        } catch (Exception e) {
            return false;
        }
    }
}
