package com.agent.training.task.service.impl;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.exception.DifyException;
import com.agent.training.task.converter.TaskConverter;
import com.agent.training.task.dto.TaskDTO;
import com.agent.training.task.entity.TaskRepository;
import com.agent.training.task.model.FromAppTaskRequest;
import com.agent.training.dify.client.DifyAdminClient;
import com.agent.training.task.service.GenericGradingService;
import com.agent.training.task.service.TaskManageService;
import com.agent.training.task.service.TaskService;
import com.agent.training.task.service.KnowledgeQaGradingService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;

import com.dify.infra.console.client.DifyWorkflowClient;
import com.agent.training.dify.dto.DifyAppSummary;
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
    private final ObjectMapper objectMapper;
    private final com.agent.training.task.service.TaskPublicationService publications;
    private final KnowledgeQaGradingService knowledgeGrading;
    private final GenericGradingService genericGrading;

    @Override
    public TaskRepository createOrGetDraftByApp(FromAppTaskRequest request, UUID teacherId) {
        String difyAppId = request.getDifyAppId().trim();
        DifyAppSummary app = fetchDifyAppById(difyAppId);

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
        task.setRuntimeMonitorTeacherId(teacherId);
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
    private DifyAppSummary fetchDifyAppById(String difyAppId) {
        try {
            List<DifyAppSummary> apps = difyAdminClient.getAppList();
            return apps.stream().filter(a -> difyAppId.equals(a.getId())).findFirst().orElse(null);
        } catch (Exception e) {
            log.warn("获取 Dify App 列表失败: {}", e.getMessage());
            return null;
        }
    }

    /** 将任务上的应用名称、mode 与 Dify 控制台同步到数据库 */
    private void syncTaskAppInfoFromDify(TaskRepository task, DifyAppSummary app) {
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
            taskService.lambdaUpdate().eq(TaskRepository::getId, task.getId())
                    .set(TaskRepository::getDifyAppName, task.getDifyAppName())
                    .set(TaskRepository::getDifyAppMode, task.getDifyAppMode()).update();
            log.info("已从 Dify 同步应用信息到任务: taskId={}, difyAppName={}", task.getId(), task.getDifyAppName());
        }
    }

    @Override
    public TaskRepository updateTask(UUID id, TaskDTO taskDTO) {
        TaskRepository entity = taskConverter.toEntity(taskDTO);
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
        taskService.lambdaUpdate().eq(TaskRepository::getId, id)
                .set(TaskRepository::getDifyGraph, task.getDifyGraph(),
                        "typeHandler=com.agent.training.common.handler.StringToJsonbTypeHandler")
                .set(TaskRepository::getDifyGraphUpdatedAt, task.getDifyGraphUpdatedAt()).update();
        return taskService.getTaskById(id);
    }

    @Override
    public TaskRepository publish(UUID id) {
        return publications.publish(id, knowledgeGrading.preparePublication(id), genericGrading.preparePublication(id));
    }

    @Override
    public TaskRepository unpublish(UUID id) {
        return publications.unpublish(id);
    }
}
