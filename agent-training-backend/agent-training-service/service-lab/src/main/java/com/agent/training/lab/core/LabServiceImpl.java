package com.agent.training.lab.core;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.lab.common.options.RunOptions;
import com.agent.training.lab.common.options.RunStreamOptions;
import com.agent.training.lab.common.progress.TaskProgressStatus;
import com.agent.training.lab.common.progress.entity.StudentTaskProgress;
import com.agent.training.lab.common.progress.service.StudentTaskProgressService;
import com.agent.training.lab.core.service.LabWorkflowService;
import com.agent.training.lab.common.step.StandardStepValidator;
import com.agent.training.lab.core.dto.LabRunRequest;
import com.agent.training.lab.core.dto.LabStateDTO;
import com.agent.training.lab.pool.entity.WorkflowAppPool;
import com.agent.training.lab.core.dto.*;
import com.agent.training.lab.core.validation.TaskConfigValidator;
import com.agent.training.task.client.TaskClient;
import com.agent.training.task.dto.TaskDTO;
import com.agent.training.workflow.dto.StudentWorkflowDTO;
import com.dify.infra.app.common.appinfo.client.DifyAppInfoClient;
import com.dify.infra.app.common.files.client.DifyAppFilesClient;
import com.dify.infra.app.workflow.run.client.DifyAppWorkflowClient;
import com.dify.infra.app.workflow.run.dto.StopTaskRequest;
import com.dify.infra.console.request.DifyWorkflowRunRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.Resource;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import reactor.core.publisher.Flux;

import java.util.*;

/**
 * 统一的实训服务实现（合并 StandardTrainingServiceImpl + StudentWorkflowServiceImpl）
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LabServiceImpl implements LabService {

    private final LabWorkflowService labWorkflowService;
    private final StudentTaskProgressService progressService;
    private final TaskClient taskClient;
    private final TaskConfigValidator taskConfigValidator;
    private final StandardStepValidator stepValidator;
    private final DifyAppWorkflowClient difyAppWorkflowClient;
    private final DifyAppInfoClient difyAppInfoClient;
    private final DifyAppFilesClient difyAppFilesClient;
    private final ObjectMapper objectMapper;

    /** 聊天工作流内置变量名 */
    private static final Set<String> CHAT_SYS_INPUT_KEYS = Set.of("query", "files");

    // ========== 视图与状态 ==========

    @Override
    public StandardTrainingViewDTO getView(UUID userId, UUID taskId, String mode) {
        return labWorkflowService.getView(userId, taskId, mode);
    }

    @Override
    public Map<UUID, StandardViewBatchItemDTO> getViewBatch(UUID userId, List<UUID> taskIds, String mode) {
        return labWorkflowService.getViewBatch(userId, taskIds, mode);
    }

    @Override
    public LabStateDTO getOrCreateWorkflow(UUID userId, UUID taskId, String mode) {
        TaskDTO task = taskClient.getTaskById(taskId);
        StudentTaskProgress progress = labWorkflowService.getOrCreateProgress(userId, taskId, task, mode);
        LabStateDTO dto = toLabStateDTO(progress);
        if (Boolean.TRUE.equals(progressService.isGraphEmpty(progress.getGraphData())) && task != null && task.getTemplateGraph() != null) {
            dto.setGraphData(task.getTemplateGraph());
        } else {
            ensureConversationVariablesFromTask(dto, task);
        }
        dto.setMode(mode);
        return dto;
    }

    @Override
    @Transactional
    public LabStateDTO saveWorkflow(UUID userId, UUID taskId, Object graphData, String mode) {
        if (userId == null || taskId == null) {
            throw new BusinessException("bad_request", "userId/taskId 不能为空");
        }
        TaskDTO task = taskClient.getTaskById(taskId);
        if (task == null) throw new BusinessException("task_not_found", "未找到任务: " + taskId);

        if (graphData != null) {
            try {
                Map<String, Object> graph = graphData instanceof Map ? (Map<String, Object>) graphData : objectMapper.readValue(graphData.toString(), Map.class);
                taskConfigValidator.validate(task, graph);
            } catch (BusinessException e) { throw e; }
            catch (Exception e) { throw new BusinessException("bad_graph_data", "graphData 解析失败: " + e.getMessage()); }
        }

        StudentTaskProgress progress = labWorkflowService.getProgress(userId, taskId, mode);
        if (progress == null) {
            progress = labWorkflowService.getOrCreateProgress(userId, taskId, task, mode);
        }
        String graphJson = graphData instanceof String s ? s : writeAsStringOrNull(graphData);
        labWorkflowService.saveGraph(progress, graphJson);
        progress.setGraphData(graphJson);
        progressService.updateProgress(progress);
        return toLabStateDTO(labWorkflowService.getProgress(userId, taskId, mode));
    }

    // ========== 执行 ==========

    @Override
    public Flux<ServerSentEvent<String>> runStream(UUID userId, UUID taskId, LabRunRequest request, String mode) {
        if (userId == null || taskId == null) {
            return Flux.error(new IllegalArgumentException("userId/taskId 不能为空"));
        }
        TaskDTO task = getTaskOrThrow(taskId);
        StudentTaskProgress progress = progressService.get(userId, taskId, mode);
        if (progress == null) {
            return Flux.error(new BusinessException("state_not_found", "未找到进度记录"));
        }

        // standard 模式需要校验步骤
        if ("standard".equals(mode) && !stepValidator.canRun(progress, task)) {
            return Flux.error(new BusinessException("not_completed", "标准演练需要先完成所有步骤"));
        }

        Map<String, Object> stateGraph = readAsMap(progress.getGraphData());
        if (stateGraph == null || stateGraph.isEmpty()) {
            return Flux.error(new BusinessException("empty_graph", "当前图数据为空"));
        }

        String appMode = task.getDifyAppMode() != null && !task.getDifyAppMode().isBlank() ? task.getDifyAppMode() : "workflow";

        // 处理 conversation_variables
        if (WorkflowAppPool.APP_MODE_ADVANCED_CHAT.equals(appMode) && request.getConversationVariables() != null && !request.getConversationVariables().isEmpty()) {
            stateGraph = new LinkedHashMap<>(stateGraph);
            stateGraph.put("conversation_variables", request.getConversationVariables());
        }

        @SuppressWarnings("unchecked")
        Map<String, Object> effectiveInputs = request.getInputs() != null
                ? objectMapper.convertValue(request.getInputs(), Map.class) : new LinkedHashMap<>();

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

        RunStreamOptions options = "standard".equals(mode) ? RunStreamOptions.standard(progress.getId()) : RunStreamOptions.workflow(false);
        return labWorkflowService.runStream(userId, taskId, stateGraph, consoleRequest, options, mode);
    }

    @Override
    public Flux<ServerSentEvent<String>> runChatStream(UUID userId, UUID taskId, LabRunRequest request, String mode) {
        if (userId == null || taskId == null) {
            return Flux.error(new IllegalArgumentException("userId/taskId 不能为空"));
        }
        StudentTaskProgress progress = progressService.get(userId, taskId, mode);
        if (progress == null) {
            return Flux.error(new BusinessException("state_not_found", "未找到进度记录"));
        }

        Map<String, Object> stateGraph = readAsMap(progress.getGraphData());
        if (stateGraph == null || stateGraph.isEmpty()) {
            return Flux.error(new BusinessException("empty_graph", "当前图数据为空"));
        }

        DifyWorkflowRunRequest consoleRequest = new DifyWorkflowRunRequest();
        consoleRequest.setQuery(request.getQuery() != null ? request.getQuery() : "");
        consoleRequest.setFiles(request.getFiles() != null ? request.getFiles() : Collections.emptyList());
        consoleRequest.setInputs(chatInputsWithoutQueryAndFiles(request.getInputs()));
        consoleRequest.setConversationId(request.getConversationId());
        consoleRequest.setParentMessageId(request.getParentMessageId());
        consoleRequest.setResponseMode("streaming");
        consoleRequest.setUser(userId.toString());

        RunStreamOptions options = RunStreamOptions.workflow(false);
        return labWorkflowService.runChatStream(userId, taskId, stateGraph, consoleRequest, options, mode);
    }

    @Override
    public LabStateDTO runBlocking(UUID userId, UUID taskId, LabRunRequest request, String mode) {
        DifyWorkflowRunRequest req = new DifyWorkflowRunRequest();
        req.setInputs(request.getInputs() != null ? objectMapper.convertValue(request.getInputs(), Map.class) : new LinkedHashMap<>());
        req.setResponseMode("blocking");
        req.setUser(userId.toString());

        Map<String, Object> graph = request.getGraph() != null ? request.getGraph() : new HashMap<>();

        RunOptions options = RunOptions.workflow(false);
        var res = labWorkflowService.runBlocking(userId, taskId, graph, req, options, mode);
        if (res == null) throw new BusinessException("execution_failed", "Dify 返回了空结果");
        String status = res.getStatus() != null ? res.getStatus().toUpperCase() : "FAILED";
        if ("FAILED".equals(status)) {
            throw new BusinessException("execution_failed", res.getError() != null ? res.getError() : "工作流执行失败");
        }
        StudentTaskProgress progress = labWorkflowService.getProgress(userId, taskId, mode);
        return toLabStateDTO(progress);
    }

    // ========== 标准模式特有 ==========

    @Override
    public StepValidationResultDTO validateCurrentStep(UUID userId, UUID taskId, Object graphOverride, String mode) {
        StudentTaskProgress progress = progressService.get(userId, taskId, mode);
        if (progress == null) throw new BusinessException("state_not_found", "未找到进度记录");
        TaskDTO task = getTaskOrThrow(progress.getTaskId());
        return labWorkflowService.getStepValidationResult(userId, taskId, task, toMap(graphOverride), mode);
    }

    @Override
    @Transactional
    public LabStateDTO completeCurrentStep(UUID userId, UUID taskId, Object graphOverride, String mode) {
        StudentTaskProgress progress = progressService.get(userId, taskId, mode);
        if (progress == null) throw new BusinessException("state_not_found", "未找到进度记录");
        TaskDTO task = getTaskOrThrow(progress.getTaskId());
        labWorkflowService.completeStep(userId, taskId, task, toMap(graphOverride), mode);
        return toLabStateDTO(labWorkflowService.getProgress(userId, taskId, mode));
    }

    @Override
    @Transactional
    public void submitTask(UUID userId, UUID taskId, String mode) {
        if (userId == null || taskId == null) throw new BusinessException("bad_request", "userId/taskId 不能为空");
        StudentTaskProgress progress = labWorkflowService.getProgress(userId, taskId, mode);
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

    @Override
    @Transactional
    public void resetState(UUID userId, UUID taskId, String mode) {
        if (userId == null || taskId == null) throw new IllegalArgumentException("userId 和 taskId 不能为空");
        labWorkflowService.resetProgress(userId, taskId, getTaskOrThrow(taskId), mode);
        log.info("已重置用户 {} 在任务 {} 的状态, mode={}", userId, taskId, mode);
    }

    // ========== 工具 ==========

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
        Map<String, Object> infoMap = info != null ? objectMapper.convertValue(info, Map.class) : Collections.emptyMap();
        @SuppressWarnings("unchecked")
        Map<String, Object> siteMap = site != null ? objectMapper.convertValue(site, Map.class) : Collections.emptyMap();
        return new AppInfoViewDTO(infoMap, siteMap);
    }

    @Override
    public StandardRunPreflightDTO runPreflight(UUID userId) {
        if (userId == null) {
            throw new BusinessException("bad_request", "userId 不能为空");
        }
        return labWorkflowService.runPreflight(userId);
    }

    // ========== 实验模式特有 ==========

    @Override
    public List<StudentWorkflowDTO> listWorkflows(UUID userId, UUID taskId) {
        return labWorkflowService.listProgress(userId, taskId, "experiment").stream().map(this::toStudentWorkflowDTO).toList();
    }

    @Override
    public LabStateDTO getWorkflowById(UUID id) {
        StudentTaskProgress progress = labWorkflowService.getProgressById(id);
        if (progress == null) throw new BusinessException("workflow_not_found", "未找到学生工作流: " + id);
        return toLabStateDTO(progress);
    }

    @Override
    public boolean deleteWorkflow(UUID id) {
        return labWorkflowService.removeProgress(id);
    }

    @Override
    public LabStateDTO getExecutionResult(UUID id) {
        StudentTaskProgress progress = labWorkflowService.getProgressById(id);
        if (progress == null) throw new BusinessException("workflow_not_found", "未找到学生工作流: " + id);
        String lastRunId = progress.getLastRunId();
        if (lastRunId == null) throw new BusinessException("no_execution_record", "未找到该学生工作流的执行记录");
        labWorkflowService.getExecutionResult(progress.getId());
        return toLabStateDTO(progress);
    }

    // ========== Helper Methods ==========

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

    private Map<String, Object> chatInputsWithoutQueryAndFiles(Object inputs) {
        Map<String, Object> map;
        if (inputs == null) {
            map = new HashMap<>();
        } else if (inputs instanceof Map) {
            map = new HashMap<>((Map<String, Object>) inputs);
        } else {
            map = objectMapper.convertValue(inputs, java.util.Map.class);
        }
        CHAT_SYS_INPUT_KEYS.forEach(map::remove);
        return map;
    }

    @SuppressWarnings("unchecked")
    private void ensureConversationVariablesFromTask(LabStateDTO dto, TaskDTO task) {
        if (task == null || task.getTemplateGraph() == null) return;
        Object templateVars = task.getTemplateGraph().get("conversation_variables");
        if (!(templateVars instanceof List) || ((List<?>) templateVars).isEmpty()) return;
        Object graphData = dto.getGraphData();
        if (!(graphData instanceof Map)) return;
        Map<String, Object> graphMap = (Map<String, Object>) graphData;
        Object existing = graphMap.get("conversation_variables");
        if (existing instanceof List && !((List<?>) existing).isEmpty()) return;
        graphMap.put("conversation_variables", templateVars);
        dto.setGraphData(graphMap);
    }

    private LabStateDTO toLabStateDTO(StudentTaskProgress p) {
        if (p == null) return null;
        LabStateDTO dto = new LabStateDTO();
        dto.setId(p.getId());
        dto.setUserId(p.getUserId());
        dto.setTaskId(p.getTaskId());
        dto.setName(p.getName());
        dto.setLastRunId(p.getLastRunId());
        dto.setStatus(p.getStatus());
        dto.setCurrentStepIndex(p.getCurrentStepIndex());
        dto.setProtocolVersion(p.getProtocolVersion());
        dto.setCreatedAt(p.getCreatedAt());
        dto.setUpdatedAt(p.getUpdatedAt());
        dto.setMode(p.getMode());
        try {
            if (p.getGraphData() != null) dto.setGraphData(objectMapper.readValue(p.getGraphData(), Object.class));
            if (p.getCompletedSteps() != null) dto.setCompletedSteps(objectMapper.readValue(p.getCompletedSteps(), List.class));
        } catch (Exception e) { log.warn("进度转 DTO 解析 JSON 失败", e); }
        return dto;
    }

    private StudentWorkflowDTO toStudentWorkflowDTO(StudentTaskProgress p) {
        if (p == null) return null;
        StudentWorkflowDTO dto = new StudentWorkflowDTO();
        dto.setId(p.getId());
        dto.setUserId(p.getUserId());
        dto.setTaskId(p.getTaskId());
        dto.setName(p.getName());
        dto.setLastRunId(p.getLastRunId());
        dto.setStatus(p.getStatus());
        dto.setCreatedAt(p.getCreatedAt());
        dto.setUpdatedAt(p.getUpdatedAt());
        try {
            if (p.getGraphData() != null) dto.setGraphData(objectMapper.readValue(p.getGraphData(), java.util.Map.class));
            if (p.getCompletedSteps() != null) dto.setCompletedSteps(objectMapper.readValue(p.getCompletedSteps(), List.class));
        } catch (Exception e) { log.warn("进度转 DTO 解析 JSON 失败", e); }
        return dto;
    }
}
