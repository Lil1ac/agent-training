package com.agent.training.task.service.impl;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.exception.DifyException;
import com.agent.training.task.converter.TaskConverter;
import com.agent.training.task.dto.TaskDTO;
import com.agent.training.task.entity.TaskRepository;
import com.agent.training.task.model.FromAppTaskRequest;
import com.agent.training.dify.client.DifyAdminClient;
import com.agent.training.task.service.TaskManageService;
import com.agent.training.task.service.TaskService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.dify.infra.app.common.appinfo.client.DifyAppInfoClient;
import com.dify.infra.console.client.DifyWorkflowClient;
import com.dify.infra.console.model.DifyApp;
import com.dify.infra.console.model.DifyWorkflowDraft;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@Slf4j
@RequiredArgsConstructor
public class TaskManageServiceImpl implements TaskManageService {

    private final TaskService taskService;
    private final TaskConverter taskConverter;
    private final DifyAdminClient difyAdminClient;
    private final DifyWorkflowClient difyWorkflowClient;
    private final DifyAppInfoClient difyAppInfoClient;
    private final ObjectMapper objectMapper;

    @Override
    public TaskRepository createOrGetDraftByApp(FromAppTaskRequest request) {
        String difyAppId = request.getDifyAppId().trim();
        DifyApp app = fetchDifyAppById(difyAppId);

        TaskRepository existing = taskService.getOne(new LambdaQueryWrapper<TaskRepository>()
                .eq(TaskRepository::getDifyAppId, difyAppId)
                .eq(TaskRepository::getPublishStatus, "DRAFT"));
        if (existing != null) {
            syncTaskAppInfoFromDify(existing, app);
            return existing;
        }
        TaskRepository existingAny = taskService.getOne(new LambdaQueryWrapper<TaskRepository>()
                .eq(TaskRepository::getDifyAppId, difyAppId)
                .orderByDesc(TaskRepository::getUpdatedAt)
                .last("LIMIT 1"));
        if (existingAny != null) {
            syncTaskAppInfoFromDify(existingAny, app);
            return existingAny;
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
        return task;
    }

    /** 从 Dify 控制台拉取应用信息（用于同步名称、mode） */
    private DifyApp fetchDifyAppById(String difyAppId) {
        try {
            List<DifyApp> apps = difyAdminClient.getAppList();
            return apps.stream().filter(a -> difyAppId.equals(a.getId())).findFirst().orElse(null);
        } catch (Exception e) {
            log.warn("获取 Dify App 列表失败: {}", e.getMessage());
            return null;
        }
    }

    /** 将任务上的应用名称、mode 与 Dify 控制台同步到数据库 */
    private void syncTaskAppInfoFromDify(TaskRepository task, DifyApp app) {
        if (app == null) return;
        boolean changed = false;
        if (app.getName() != null && !app.getName().equals(task.getDifyAppName())) {
            task.setDifyAppName(app.getName());
            changed = true;
        }
        if (app.getMode() != null && !app.getMode().equals(task.getDifyAppMode())) {
            task.setDifyAppMode(app.getMode());
            changed = true;
        }
        if (changed) {
            taskService.updateById(task);
            log.info("已从 Dify 同步应用信息到任务: taskId={}, difyAppName={}", task.getId(), task.getDifyAppName());
        }
    }

    @Override
    public TaskRepository updateTask(UUID id, TaskDTO taskDTO) {
        TaskRepository existing = taskService.getTaskById(id);
        TaskRepository entity = taskConverter.toEntity(taskDTO);
        // 前端 TaskVO 不包含 difyApiKey，编辑时传回空；避免用空覆盖已存储的 key
        if ((taskDTO.getDifyApiKey() == null || taskDTO.getDifyApiKey().trim().isEmpty()) && existing != null && existing.getDifyApiKey() != null) {
            entity.setDifyApiKey(existing.getDifyApiKey());
        }
        return taskService.updateTask(id, entity);
    }

    @Override
    public TaskRepository pullAnswer(UUID id) {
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
        if (draft.getEnvironmentVariables() != null && !draft.getEnvironmentVariables().isEmpty()) {
            difyGraph.put("environment_variables", draft.getEnvironmentVariables());
        }
        if (draft.getConversationVariables() != null && !draft.getConversationVariables().isEmpty()) {
            difyGraph.put("conversation_variables", draft.getConversationVariables());
        }

        try {
            task.setDifyGraph(objectMapper.writeValueAsString(difyGraph));
        } catch (Exception e) {
            log.error("序列化答案失败", e);
            throw new BusinessException("bad_request", "序列化答案失败: " + e.getMessage());
        }
        task.setDifyGraphUpdatedAt(OffsetDateTime.now());
        taskService.updateById(task);
        return taskService.getTaskById(id);
    }

    @Override
    public TaskRepository publish(UUID id) {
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
            difyAppInfoClient.getParametersBlocking(task.getDifyApiKey().trim());
        } catch (Exception e) {
            log.error("校验 dify_api_key 失败", e);
            throw new BusinessException("bad_request", "dify_api_key 校验失败，请确认 Key 正确且可访问: " + e.getMessage());
        }

        task.setPublishStatus("PUBLISHED");
        task.setPublishedAt(OffsetDateTime.now());
        taskService.updateById(task);
        return taskService.getTaskById(id);
    }

    @Override
    public TaskRepository unpublish(UUID id) {
        TaskRepository task = taskService.getTaskById(id);
        if (task == null) {
            throw new BusinessException("not_found", "任务不存在");
        }
        task.setPublishStatus("DRAFT");
        taskService.updateById(task);
        return taskService.getTaskById(id);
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
