package com.agent.training.lab.common.service.impl;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.exception.PoolErrorCodes;
import com.agent.training.execution.client.ExecutionClient;
import com.agent.training.lab.common.console.LabWorkflowExecutionService;
import com.agent.training.lab.common.lock.WorkflowRunLockManager;
import com.agent.training.lab.common.options.RunOptions;
import com.agent.training.lab.common.options.RunStreamOptions;
import com.agent.training.lab.common.progress.TaskProgressStatus;
import com.agent.training.lab.common.progress.entity.StudentTaskProgress;
import com.agent.training.lab.common.progress.service.StudentTaskProgressService;
import com.agent.training.lab.common.timeout.RunningWorkflowRegistry;
import com.agent.training.lab.common.service.LabWorkflowService;
import com.agent.training.lab.common.step.StandardStepValidator;
import com.agent.training.lab.pool.entity.WorkflowAppPool;
import com.agent.training.lab.pool.service.WorkflowAppPoolService;
import com.agent.training.lab.standard.dto.StandardStepProtocolDTO;
import com.agent.training.lab.standard.dto.StandardTrainingViewDTO;
import com.agent.training.lab.standard.dto.StudentStandardStateDTO;
import com.agent.training.lab.standard.dto.StepValidationResultDTO;
import com.agent.training.lab.workflow.service.validation.TaskConfigValidator;
import com.agent.training.task.client.TaskClient;
import com.agent.training.task.dto.TaskDTO;
import com.dify.infra.app.common.appinfo.client.DifyAppInfoClient;
import com.dify.infra.app.common.appinfo.dto.AppParametersResponse;
import com.dify.infra.console.request.DifyWorkflowRunRequest;
import com.dify.infra.console.response.DifyWorkflowRunResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Lab 工作流统一入口实现：委托进度、步骤校验、执行层，按 RunOptions 分支。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LabWorkflowServiceImpl implements LabWorkflowService {

    private final StudentTaskProgressService progressService;
    private final StandardStepValidator stepValidator;
    private final TaskClient taskClient;
    private final TaskConfigValidator taskConfigValidator;
    private final LabWorkflowExecutionService labWorkflowExecutionService;
    private final ExecutionClient executionClient;
    private final WorkflowRunLockManager workflowRunLockManager;
    private final WorkflowAppPoolService workflowAppPoolService;
    private final DifyAppInfoClient difyAppInfoClient;
    private final ObjectMapper objectMapper;
    private final RunningWorkflowRegistry runningWorkflowRegistry;

    @Override
    public StudentTaskProgress getOrCreateProgress(UUID userId, UUID taskId, TaskDTO task) {
        return progressService.getOrCreate(userId, taskId, task);
    }

    @Override
    public StudentTaskProgress getProgress(UUID userId, UUID taskId) {
        return progressService.get(userId, taskId);
    }

    @Override
    public StudentTaskProgress getProgressById(UUID id) {
        return progressService.getById(id);
    }

    @Override
    public List<StudentTaskProgress> listProgress(UUID userId, UUID taskId) {
        return progressService.list(userId, taskId);
    }

    @Override
    public void saveGraph(StudentTaskProgress progress, String graphData) {
        progressService.saveGraph(progress, graphData);
    }

    @Override
    public void saveGraph(UUID progressId, String graphData) {
        progressService.saveGraph(progressId, graphData);
    }

    @Override
    public void resetProgress(UUID userId, UUID taskId, TaskDTO task) {
        progressService.resetForStandard(userId, taskId, task);
    }

    @Override
    public boolean removeProgress(UUID progressId) {
        return progressService.removeById(progressId);
    }

    @Override
    public StandardTrainingViewDTO getStandardView(UUID userId, UUID taskId) {
        TaskDTO task = getTaskOrThrow(taskId);
        StandardStepProtocolDTO protocol = stepValidator.parseProtocol(task, taskId);
        StudentTaskProgress progress = progressService.getOrCreate(userId, taskId, task);
        if (TaskProgressStatus.isNotStartedOrNull(progress.getStatus())) {
            progressService.updateStatus(progress.getId(), TaskProgressStatus.IN_PROGRESS);
            progress = progressService.get(userId, taskId);
        }

        Map<String, Object> parameters = null;
        if (task.getDifyApiKey() != null && !task.getDifyApiKey().isBlank()) {
            try {
                AppParametersResponse response = difyAppInfoClient.getParametersBlocking(task.getDifyApiKey());
                @SuppressWarnings("unchecked")
                Map<String, Object> params = objectMapper.convertValue(response, Map.class);
                parameters = params;
            } catch (Exception e) {
                log.warn("获取 Dify 参数失败 taskId={}: {}", taskId, e.getMessage());
            }
        }

        StandardTrainingViewDTO view = new StandardTrainingViewDTO();
        view.setTaskId(taskId);
        view.setTaskName(task.getName());
        view.setTaskDescription(task.getDescription());
        view.setDifficulty(task.getDifficulty());
        view.setTaskGraphData(task.getTemplateGraph());
        view.setProtocol(protocol);
        view.setState(toStandardStateDTO(progress));
        view.setParameters(parameters);
        view.setDifyAppMode(task.getDifyAppMode());
        view.setTestCases(task.getTestCases() != null ? task.getTestCases() : Collections.emptyList());
        return view;
    }

    @Override
    public StepValidationResultDTO getStepValidationResult(UUID userId, UUID taskId, TaskDTO task, Map<String, Object> graphOverride) {
        StudentTaskProgress progress = progressService.get(userId, taskId);
        if (progress == null) throw new BusinessException("standard_state_not_found", "未找到进度记录");
        if (graphOverride != null) {
            try {
                progressService.saveGraph(progress, objectMapper.writeValueAsString(graphOverride));
                progress = progressService.get(userId, taskId);
            } catch (Exception e) {
                log.warn("保存图数据失败", e);
            }
        }
        return stepValidator.validateCurrentStep(progress, task);
    }

    @Override
    public void validateStep(UUID userId, UUID taskId, TaskDTO task, Map<String, Object> graphOverride) {
        StepValidationResultDTO result = getStepValidationResult(userId, taskId, task, graphOverride);
        if (!result.isPassed()) throw new BusinessException("step_validation_failed", "当前步骤校验未通过");
    }

    @Override
    public StudentStandardStateDTO getStandardStateDTO(UUID userId, UUID taskId) {
        return toStandardStateDTO(progressService.get(userId, taskId));
    }

    @Override
    public StudentTaskProgress completeStep(UUID userId, UUID taskId, TaskDTO task, Map<String, Object> graphOverride) {
        StudentTaskProgress progress = progressService.get(userId, taskId);
        if (progress == null) throw new BusinessException("standard_state_not_found", "未找到进度记录");
        if (graphOverride != null) {
            try {
                progressService.saveGraph(progress, objectMapper.writeValueAsString(graphOverride));
                progress = progressService.get(userId, taskId);
            } catch (Exception e) {
                log.warn("保存图数据失败", e);
            }
        }
        StandardStepProtocolDTO protocol = stepValidator.parseProtocol(task, progress.getTaskId());
        StandardStepProtocolDTO.StepDTO step = stepValidator.getCurrentStep(protocol, progress.getCurrentStepIndex());
        StepValidationResultDTO validation = stepValidator.validateCurrentStep(progress, task);
        if (!validation.isPassed()) throw new BusinessException("step_validation_failed", "当前步骤校验未通过");
        stepValidator.completeCurrentStep(progress, task, step);
        return progressService.get(userId, taskId);
    }

    @Override
    public Flux<ServerSentEvent<String>> runStream(UUID userId, UUID taskId, Map<String, Object> graph,
                                                    DifyWorkflowRunRequest request, RunStreamOptions options) {
        TaskDTO task = getTaskOrThrow(taskId);
        String runLockKey = workflowRunLockManager.lockKeyForUser(userId.toString());
        WorkflowRunLockManager.LockHandle lockHandle = workflowRunLockManager.tryAcquire(runLockKey);
        if (lockHandle == null) {
            return Flux.error(new BusinessException("workflow_running", "用户正在执行其他工作流，请稍后重试"));
        }
        String appMode = appMode(task);
        String difyAppId;
        try {
            difyAppId = workflowAppPoolService.allocate(userId, appMode);
        } catch (Exception e) {
            workflowRunLockManager.release(lockHandle);
            return Flux.error(new BusinessException("app_pool_unavailable", "暂无可用执行环境，请稍后重试"));
        }
        try {
            taskConfigValidator.validate(task, graph);
        } catch (BusinessException e) {
            workflowAppPoolService.release(difyAppId, userId);
            workflowRunLockManager.release(lockHandle);
            return Flux.error(e);
        }
        StudentTaskProgress progress = progressService.getOrCreate(userId, taskId, task);
        try {
            progressService.saveGraph(progress, objectMapper.writeValueAsString(graph));
        } catch (Exception e) {
            workflowAppPoolService.release(difyAppId, userId);
            workflowRunLockManager.release(lockHandle);
            log.warn("序列化图数据失败", e);
            return Flux.error(new BusinessException("bad_graph_data", "图数据序列化失败"));
        }
        if (options != null && options.isRequireStepValidation() && !stepValidator.canRun(progress, task)) {
            workflowAppPoolService.release(difyAppId, userId);
            workflowRunLockManager.release(lockHandle);
            return Flux.error(new BusinessException("steps_not_completed", "要求先完成标准步骤协议的所有步骤引导"));
        }
        String difyApiKey = task.getDifyApiKey() != null ? task.getDifyApiKey() : "";
        runningWorkflowRegistry.register(userId, taskId, difyApiKey);
        Runnable onFinally = () -> {
            runningWorkflowRegistry.unregister(userId);
            workflowAppPoolService.release(difyAppId, userId);
            workflowRunLockManager.release(lockHandle);
        };
        Object inputsForTrace = buildInputsForTrace(request);
        String initialConversationId = request != null && request.getConversationId() != null && !request.getConversationId().isBlank() ? request.getConversationId() : null;
        return labWorkflowExecutionService.runStream(
                difyAppId, appMode, graph, request, userId, taskId, progress.getId(), inputsForTrace, onFinally, initialConversationId);
    }

    @Override
    public DifyWorkflowRunResponse runBlocking(UUID userId, UUID taskId, Map<String, Object> graph,
                                               DifyWorkflowRunRequest request, RunOptions options) {
        TaskDTO task = getTaskOrThrow(taskId);
        String runLockKey = workflowRunLockManager.lockKeyForUser(userId.toString());
        WorkflowRunLockManager.LockHandle lockHandle = workflowRunLockManager.tryAcquire(runLockKey);
        if (lockHandle == null) {
            throw new BusinessException("workflow_running", "该学生已有正在运行的实验，请稍后重试");
        }
        String appMode = appMode(task);
        String difyAppId = null;
        try {
            difyAppId = workflowAppPoolService.allocate(userId, appMode);
            taskConfigValidator.validate(task, graph);
            StudentTaskProgress progress = progressService.getOrCreate(userId, taskId, task);
            try {
                progressService.saveGraph(progress, objectMapper.writeValueAsString(graph));
            } catch (Exception e) {
                log.warn("序列化图数据失败", e);
            }
            if (options != null && options.isRequireStepValidation() && !stepValidator.canRun(progress, task)) {
                throw new BusinessException("steps_not_completed", "要求先完成标准步骤协议的所有步骤引导");
            }
            if (request == null) request = new DifyWorkflowRunRequest();
            request.setResponseMode("blocking");
            request.setUser(userId.toString());
            return labWorkflowExecutionService.runBlocking(
                    difyAppId, appMode, graph, request, userId, taskId, progress.getId(), request.getInputs());
        } catch (BusinessException e) {
            if (PoolErrorCodes.WORKFLOW_POOL_EXHAUSTED.equals(e.getErrorCode())
                    || PoolErrorCodes.APP_POOL_QUEUED.equals(e.getErrorCode())) {
                throw new BusinessException(PoolErrorCodes.APP_POOL_UNAVAILABLE, "暂无可用执行环境，请稍后重试");
            }
            throw e;
        } catch (Exception e) {
            log.error("执行工作流异常", e);
            throw new BusinessException("workflow_execution_failed", e.getMessage());
        } finally {
            if (difyAppId != null) workflowAppPoolService.release(difyAppId, userId);
            workflowRunLockManager.release(lockHandle);
        }
    }

    @Override
    public Flux<ServerSentEvent<String>> runChatStream(UUID userId, UUID taskId, Map<String, Object> graph,
                                                       DifyWorkflowRunRequest request, RunStreamOptions options) {
        return runStream(userId, taskId, graph, request, options);
    }

    @Override
    public Object getExecutionResult(UUID progressId) {
        StudentTaskProgress progress = progressService.getById(progressId);
        if (progress == null) throw new BusinessException("workflow_not_found", "未找到学生工作流: " + progressId);
        String lastRunId = progress.getLastRunId();
        if (lastRunId == null) throw new BusinessException("no_execution_record", "未找到该学生工作流的执行记录");
        return executionClient.getTrace(UUID.fromString(lastRunId));
    }

    /**
     * 构建落库用的 inputs：聊天工作流时把 request.query 并入，以便运行记录中能展示用户问题。
     */
    private Object buildInputsForTrace(DifyWorkflowRunRequest request) {
        Map<String, Object> base = request != null && request.getInputs() != null
                ? (request.getInputs() instanceof Map ? new LinkedHashMap<>((Map<String, Object>) request.getInputs()) : objectMapper.convertValue(request.getInputs(), Map.class))
                : new LinkedHashMap<>();
        if (request != null && request.getQuery() != null && !request.getQuery().isBlank()) {
            base.put("query", request.getQuery());
        }
        return base;
    }

    private TaskDTO getTaskOrThrow(UUID taskId) {
        TaskDTO task = taskClient.getTaskById(taskId);
        if (task == null) throw new BusinessException("task_not_found", "未找到任务: " + taskId);
        return task;
    }

    private static String appMode(TaskDTO task) {
        return (task.getDifyAppMode() != null && !task.getDifyAppMode().isBlank())
                ? task.getDifyAppMode() : WorkflowAppPool.APP_MODE_WORKFLOW;
    }

    private StudentStandardStateDTO toStandardStateDTO(StudentTaskProgress p) {
        if (p == null) return null;
        StudentStandardStateDTO dto = new StudentStandardStateDTO();
        dto.setId(p.getId());
        dto.setUserId(p.getUserId());
        dto.setTaskId(p.getTaskId());
        dto.setStatus(p.getStatus());
        dto.setCurrentStepIndex(p.getCurrentStepIndex());
        dto.setProtocolVersion(p.getProtocolVersion());
        dto.setCreatedAt(p.getCreatedAt());
        dto.setUpdatedAt(p.getUpdatedAt());
        dto.setCompletedSteps(readAsStringList(p.getCompletedSteps()));
        dto.setGraphData(readAsObject(p.getGraphData()));
        return dto;
    }

    private List<String> readAsStringList(String json) {
        if (json == null || json.isBlank()) return Collections.emptyList();
        try {
            List<?> list = objectMapper.readValue(json, List.class);
            if (list == null) return Collections.emptyList();
            return list.stream().filter(Objects::nonNull).map(Object::toString).toList();
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    private Object readAsObject(String json) {
        if (json == null || json.isBlank()) return null;
        try {
            return objectMapper.readValue(json, Object.class);
        } catch (Exception e) {
            return null;
        }
    }
}
