package com.agent.training.lab.standard.service.impl;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.execution.client.ExecutionClient;
import com.agent.training.execution.dto.ExecutionTraceDTO;
import com.agent.training.common.workflow.stream.WorkflowStreamAuditContext;
import com.agent.training.common.workflow.stream.WorkflowStreamEventParser;
import com.agent.training.execution.stream.WorkflowStreamTraceBuilder;
import com.agent.training.lab.common.console.ConsoleDraftSyncService;
import com.agent.training.lab.common.progress.TaskProgressStatus;
import com.agent.training.lab.common.progress.entity.StudentTaskProgress;
import com.agent.training.lab.common.progress.service.StudentTaskProgressService;
import com.agent.training.lab.common.timeout.RunningWorkflowRegistry;
import com.agent.training.lab.common.service.LabWorkflowService;
import com.agent.training.lab.common.step.StandardStepValidator;
import com.agent.training.lab.standard.dto.*;
import com.agent.training.lab.standard.service.StandardTrainingService;
import com.fasterxml.jackson.databind.JsonNode;
import com.agent.training.task.client.TaskClient;
import com.agent.training.task.dto.TaskDTO;
import com.dify.infra.app.common.appinfo.client.DifyAppInfoClient;
import com.dify.infra.app.common.files.client.DifyAppFilesClient;
import com.dify.infra.app.workflow.run.client.DifyAppWorkflowClient;
import com.dify.infra.app.workflow.run.dto.StopTaskRequest;
import com.dify.infra.console.client.DifyWorkflowClient;
import com.dify.infra.console.request.DifyWorkflowRunRequest;
import com.agent.training.lab.common.lock.WorkflowRunLockManager;
import com.agent.training.lab.pool.entity.WorkflowAppPool;
import com.agent.training.lab.pool.service.WorkflowAppPoolService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.util.*;

/**
 * 标准演练模式服务实现类
 */
@Service
@Slf4j
public class StandardTrainingServiceImpl implements StandardTrainingService {

    @Autowired
    private StudentTaskProgressService progressService;
    @Autowired
    private StandardStepValidator stepValidator;
    @Autowired
    private ConsoleDraftSyncService consoleDraftSyncService;
    @Autowired
    private TaskClient taskClient;

    @Autowired
    private ExecutionClient executionClient;

    @Autowired
    private DifyAppWorkflowClient difyAppWorkflowClient;

    @Autowired
    private DifyWorkflowClient difyWorkflowClient;

    @Autowired
    private WorkflowRunLockManager workflowRunLockManager;

    @Autowired
    private WorkflowAppPoolService workflowAppPoolService;

    @Autowired
    private LabWorkflowService labWorkflowService;

    @Autowired
    private DifyAppInfoClient difyAppInfoClient;

    @Autowired
    private DifyAppFilesClient difyAppFilesClient;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private RunningWorkflowRegistry runningWorkflowRegistry;

    @Override
    public StandardTrainingViewDTO getView(UUID userId, UUID taskId) {
        return labWorkflowService.getStandardView(userId, taskId);
    }

    @Override
    public Map<UUID, StandardViewBatchItemDTO> getViewBatch(UUID userId, List<UUID> taskIds) {
        return labWorkflowService.getStandardViewBatch(userId, taskIds);
    }

    @Override
    public StandardRunPreflightDTO runPreflight(UUID userId) {
        if (userId == null) {
            throw new BusinessException("bad_request", "userId 不能为空");
        }
        String lockKey = workflowRunLockManager.lockKeyForUser(userId.toString());
        boolean lockHeld = workflowRunLockManager.isLocked(lockKey);
        boolean registered = runningWorkflowRegistry.isRunning(userId);
        StandardRunPreflightDTO dto = new StandardRunPreflightDTO();
        dto.setRunning(lockHeld || registered);
        return dto;
    }

    @Override
    @Transactional
    public StudentStandardStateDTO saveGraph(SaveStandardGraphRequest request) {
        if (request == null || request.getUserId() == null || request.getTaskId() == null) {
            throw new BusinessException("bad_request", "userId/taskId 不能为空");
        }
        TaskDTO task = getTaskOrThrow(request.getTaskId());
        StudentTaskProgress progress = labWorkflowService.getOrCreateProgress(request.getUserId(), request.getTaskId(), task);
        String graphJson = request.getGraphData() instanceof String s ? s : writeAsStringOrNull(request.getGraphData());
        labWorkflowService.saveGraph(progress, graphJson);
        return labWorkflowService.getStandardStateDTO(request.getUserId(), request.getTaskId());
    }

    @Override
    public StepValidationResultDTO validateCurrentStep(StepActionRequest request) {
        StudentTaskProgress progress = labWorkflowService.getProgress(request.getUserId(), request.getTaskId());
        if (progress == null) throw new BusinessException("standard_state_not_found", "未找到标准演练进度记录");
        TaskDTO task = getTaskOrThrow(progress.getTaskId());
        return labWorkflowService.getStepValidationResult(request.getUserId(), request.getTaskId(), task, toMap(request.getGraphData()));
    }

    @Override
    @Transactional
    public StudentStandardStateDTO completeCurrentStep(StepActionRequest request) {
        StudentTaskProgress progress = labWorkflowService.getProgress(request.getUserId(), request.getTaskId());
        if (progress == null) throw new BusinessException("standard_state_not_found", "未找到标准演练进度记录");
        TaskDTO task = getTaskOrThrow(progress.getTaskId());
        labWorkflowService.completeStep(request.getUserId(), request.getTaskId(), task, toMap(request.getGraphData()));
        return labWorkflowService.getStandardStateDTO(request.getUserId(), request.getTaskId());
    }

    private void saveExecutionTraceAsync(UUID userId, UUID taskId, Object inputs, WorkflowStreamAuditContext ctx) {
        ExecutionTraceDTO trace = WorkflowStreamTraceBuilder.buildTrace(
                ctx, userId, taskId, inputs, "STANDARD", null, objectMapper, null);
        Mono.fromRunnable(() -> {
            try {
                executionClient.saveTrace(trace);
            } catch (Exception e) {
                log.error("保存审计记录失败", e);
            }
        })
                .subscribeOn(Schedulers.boundedElastic())
                .subscribe();
    }

    @Override
    public Flux<ServerSentEvent<String>> runStream(RunStandardRequest request) {
        if (request == null || request.getUserId() == null || request.getTaskId() == null) {
            return Flux.error(new IllegalArgumentException("userId/taskId 不能为空"));
        }
        UUID userId = request.getUserId();
        UUID taskId = request.getTaskId();
        Object inputs = request.getInputs();
        TaskDTO task = getTaskOrThrow(taskId);
        StudentTaskProgress progress = progressService.get(userId, taskId);
        if (progress == null) {
            return Flux.error(new BusinessException("standard_state_not_found", "未找到标准演练进度记录"));
        }
        if (!stepValidator.canRun(progress, task)) {
            return Flux.error(new BusinessException("standard_not_completed", "标准演练需要先完成所有步骤"));
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> effectiveInputs = inputs != null ? objectMapper.convertValue(inputs, Map.class) : new LinkedHashMap<>();

        String runLockKey = workflowRunLockManager.lockKeyForUser(userId.toString());
        WorkflowRunLockManager.LockHandle lockHandle = workflowRunLockManager.tryAcquire(runLockKey);
        if (lockHandle == null) {
            return Flux.error(new BusinessException("workflow_running", "该学生已有正在运行的实验，请稍后重试"));
        }

        String appMode = (task.getDifyAppMode() != null && !task.getDifyAppMode().isBlank()) ? task.getDifyAppMode() : "workflow";
        String difyAppId;
        try {
            difyAppId = workflowAppPoolService.allocate(userId, appMode);
        } catch (Exception e) {
            workflowRunLockManager.release(lockHandle);
            return Flux.error(new BusinessException("app_pool_unavailable", "暂无可用执行环境，请稍后重试"));
        }

        Map<String, Object> stateGraph = readAsMap(progress.getGraphData());
        if (stateGraph == null || stateGraph.isEmpty()) {
            workflowAppPoolService.release(difyAppId, userId);
            workflowRunLockManager.release(lockHandle);
            return Flux.error(new BusinessException("standard_state_empty_graph", "当前演练图数据为空"));
        }
        if (WorkflowAppPool.APP_MODE_ADVANCED_CHAT.equals(appMode) && request.getConversationVariables() != null && !request.getConversationVariables().isEmpty()) {
            stateGraph = new LinkedHashMap<>(stateGraph);
            stateGraph.put("conversation_variables", request.getConversationVariables());
        }

        try {
            consoleDraftSyncService.syncDraft(difyAppId, stateGraph, appMode);
        } catch (Exception e) {
            log.warn("标准演练同步草稿失败: {}", e.getMessage());
            workflowAppPoolService.release(difyAppId, userId);
            workflowRunLockManager.release(lockHandle);
            return Flux.error(new BusinessException("sync_failed_before_run", "同步失败: " + e.getMessage()));
        }

        String difyApiKey = task.getDifyApiKey() != null ? task.getDifyApiKey() : "";
        runningWorkflowRegistry.register(userId, taskId, difyApiKey);

        DifyWorkflowRunRequest consoleRequest = new DifyWorkflowRunRequest();
        consoleRequest.setInputs(effectiveInputs);
        consoleRequest.setResponseMode("streaming");
        consoleRequest.setUser(userId.toString());
        if (WorkflowAppPool.APP_MODE_ADVANCED_CHAT.equals(appMode)) {
            if (request.getQuery() != null) consoleRequest.setQuery(request.getQuery());
            if (request.getConversationId() != null && !request.getConversationId().isBlank())
                consoleRequest.setConversationId(request.getConversationId());
            if (request.getParentMessageId() != null && !request.getParentMessageId().isBlank())
                consoleRequest.setParentMessageId(request.getParentMessageId());
        }

        WorkflowStreamAuditContext ctx = new WorkflowStreamAuditContext(true);
        WorkflowStreamEventParser parser = new WorkflowStreamEventParser(objectMapper);

        return difyWorkflowClient.runWorkflowDraftFlux(difyAppId, consoleRequest, appMode)
                .doFinally(signalType -> {
                    runningWorkflowRegistry.unregister(userId);
                    workflowAppPoolService.release(difyAppId, userId);
                    workflowRunLockManager.release(lockHandle);
                })
                .doOnNext(sse -> {
                    String jsonStr = sse.data();
                    if (jsonStr == null) return;
                    try {
                        JsonNode root = objectMapper.readTree(jsonStr);
                        String taskIdStr = null;
                        if (root.has("task_id") && root.get("task_id").isTextual()) taskIdStr = root.get("task_id").asText();
                        else if (root.has("data") && root.get("data").isObject() && root.get("data").has("task_id"))
                            taskIdStr = root.get("data").get("task_id").asText(null);
                        if (taskIdStr != null && !taskIdStr.isBlank()) runningWorkflowRegistry.updateDifyTaskId(userId, taskIdStr);
                        String event = root.has("event") ? root.path("event").asText() : null;
                        JsonNode dataNode = root.has("data") && root.get("data").isObject() ? root.get("data") : null;
                        if (event != null && dataNode != null) {
                            parser.parseEvent(event, dataNode, ctx);
                        }
                    } catch (Exception e) {
                        log.warn("解析标准演练 SSE 失败: {}", e.getMessage());
                    }
                })
                .doOnComplete(() -> saveExecutionTraceAsync(userId, taskId, effectiveInputs, ctx));
    }

    @Override
    public void stopRun(UUID userId, UUID taskId, String difyTaskId) {
        if (userId == null || taskId == null || difyTaskId == null || difyTaskId.isBlank()) {
            throw new BusinessException("bad_request", "userId、taskId、difyTaskId 不能为空");
        }
        TaskDTO task = getTaskOrThrow(taskId);
        if (task.getDifyApiKey() == null || task.getDifyApiKey().isBlank()) {
            throw new BusinessException("dify_api_key_missing", "任务未配置发布态 Dify API Key");
        }
        StopTaskRequest stopReq = new StopTaskRequest();
        stopReq.setUser(userId.toString());
        difyAppWorkflowClient.stopWorkflowTaskBlocking(task.getDifyApiKey(), difyTaskId, stopReq);
    }

    @Override
    public String uploadFile(UUID taskId, UUID userId, Resource fileResource) {
        if (taskId == null || userId == null || fileResource == null) {
            throw new BusinessException("bad_request", "taskId、userId、file 不能为空且文件需有效");
        }
        TaskDTO task = getTaskOrThrow(taskId);
        if (task.getDifyApiKey() == null || task.getDifyApiKey().isBlank()) {
            throw new BusinessException("dify_api_key_missing", "任务未配置发布态 Dify API Key");
        }
        var response = difyAppFilesClient.uploadFileBlocking(task.getDifyApiKey(), fileResource, userId.toString());
        return response != null ? response.getId() : null;
    }

    @Override
    public AppInfoViewDTO getAppInfo(UUID taskId) {
        TaskDTO task = getTaskOrThrow(taskId);
        if (task.getDifyApiKey() == null || task.getDifyApiKey().isBlank()) {
            throw new BusinessException("dify_api_key_missing", "任务未配置发布态 Dify API Key");
        }
        Object info = difyAppInfoClient.getInfoBlocking(task.getDifyApiKey());
        Object site = difyAppInfoClient.getSiteBlocking(task.getDifyApiKey());
        @SuppressWarnings("unchecked")
        Map<String, Object> infoMap = info != null ? objectMapper.convertValue(info, Map.class)
                : Collections.emptyMap();
        @SuppressWarnings("unchecked")
        Map<String, Object> siteMap = site != null ? objectMapper.convertValue(site, Map.class)
                : Collections.emptyMap();
        return new AppInfoViewDTO(infoMap, siteMap);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void resetState(UUID userId, UUID taskId) {
        if (userId == null || taskId == null) throw new IllegalArgumentException("userId 和 taskId 不能为空");
        labWorkflowService.resetProgress(userId, taskId, getTaskOrThrow(taskId));
        log.info("已重置用户 {} 在任务 {} 的演练状态", userId, taskId);
    }

    @Override
    @Transactional
    public void submitTask(UUID userId, UUID taskId) {
        if (userId == null || taskId == null) throw new BusinessException("bad_request", "userId/taskId 不能为空");
        StudentTaskProgress progress = labWorkflowService.getProgress(userId, taskId);
        if (progress == null) throw new BusinessException("progress_not_found", "未找到该任务的进度记录");
        String status = progress.getStatus();
        if (TaskProgressStatus.SUBMITTED.equals(status)) {
            throw new BusinessException("already_submitted", "该任务已提交");
        }
        if (!TaskProgressStatus.IN_PROGRESS.equals(status)) {
            throw new BusinessException("invalid_status", "请先开始任务后再提交");
        }
        TaskDTO task = getTaskOrThrow(taskId);
        if (!stepValidator.canRun(progress, task)) {
            throw new BusinessException("steps_not_completed", "请先完成所有步骤引导后再提交");
        }
        if (progress.getLastRunId() == null || progress.getLastRunId().isBlank()) {
            throw new BusinessException("no_run_yet", "请至少执行一次工作流后再提交");
        }
        progressService.updateStatus(progress.getId(), TaskProgressStatus.SUBMITTED);
        log.info("用户 {} 已提交任务 {}", userId, taskId);
    }

    private TaskDTO getTaskOrThrow(UUID taskId) {
        TaskDTO task = taskClient.getTaskById(taskId);
        if (task == null) throw new BusinessException("task_not_found", "未找到任务: " + taskId);
        return task;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> toMap(Object graphData) {
        if (graphData == null) return null;
        if (graphData instanceof Map) return (Map<String, Object>) graphData;
        if (graphData instanceof String s && !s.isBlank()) {
            try {
                return objectMapper.readValue(s, Map.class);
            } catch (Exception e) {
                return null;
            }
        }
        return null;
    }

    private String writeAsStringOrNull(Object value) {
        if (value == null) return null;
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            throw new BusinessException("json_write_failed", "JSON 序列化失败: " + e.getMessage());
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> readAsMap(String json) {
        if (json == null || json.isBlank()) return Collections.emptyMap();
        try {
            return objectMapper.readValue(json, Map.class);
        } catch (Exception e) {
            throw new BusinessException("json_read_failed", "graphData 解析失败: " + e.getMessage());
        }
    }
}
