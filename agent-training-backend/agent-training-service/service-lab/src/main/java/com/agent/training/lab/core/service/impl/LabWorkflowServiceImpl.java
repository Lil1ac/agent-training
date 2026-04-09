package com.agent.training.lab.core.service.impl;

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
import com.agent.training.lab.core.service.LabWorkflowService;
import com.agent.training.lab.common.step.StandardStepValidator;
import com.agent.training.lab.pool.entity.WorkflowAppPool;
import com.agent.training.lab.pool.service.WorkflowAppPoolService;
import com.agent.training.lab.core.dto.StandardStepProtocolDTO;
import com.agent.training.lab.core.dto.StandardTrainingViewDTO;
import com.agent.training.lab.core.dto.StandardViewBatchItemDTO;
import com.agent.training.lab.core.dto.StudentStandardStateDTO;
import com.agent.training.lab.core.dto.StepValidationResultDTO;
import com.agent.training.lab.core.validation.TaskConfigValidator;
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
    public StudentTaskProgress getOrCreateProgress(UUID userId, UUID taskId, TaskDTO task, String mode) {
        return progressService.getOrCreate(userId, taskId, task, mode);
    }

    @Override
    public StudentTaskProgress getProgress(UUID userId, UUID taskId, String mode) {
        return progressService.get(userId, taskId, mode);
    }

    @Override
    public StudentTaskProgress getProgressById(UUID id) {
        return progressService.getById(id);
    }

    @Override
    public List<StudentTaskProgress> listProgress(UUID userId, UUID taskId, String mode) {
        return progressService.list(userId, taskId, mode);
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
    public void resetProgress(UUID userId, UUID taskId, TaskDTO task, String mode) {
        progressService.resetForStandard(userId, taskId, task, mode);
    }

    @Override
    public boolean removeProgress(UUID progressId) {
        return progressService.removeById(progressId);
    }

    @Override
    public StandardTrainingViewDTO getView(UUID userId, UUID taskId, String mode) {
        TaskDTO task = getTaskOrThrow(taskId);
        StandardStepProtocolDTO protocol = stepValidator.parseProtocol(task, taskId);
        StudentTaskProgress progress = progressService.getOrCreate(userId, taskId, task, mode);
        if (TaskProgressStatus.isNotStartedOrNull(progress.getStatus())) {
            progressService.updateStatus(progress.getId(), TaskProgressStatus.IN_PROGRESS);
            progress = progressService.get(userId, taskId, mode);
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
        view.setState(toStateDTO(progress));
        view.setParameters(parameters);
        view.setDifyAppMode(task.getDifyAppMode());
        view.setTestCases(task.getTestCases() != null ? task.getTestCases() : Collections.emptyList());
        return view;
    }

    @Override
    public Map<UUID, StandardViewBatchItemDTO> getViewBatch(UUID userId, List<UUID> taskIds, String mode) {
        Map<UUID, StandardViewBatchItemDTO> result = new LinkedHashMap<>();
        if (taskIds == null || taskIds.isEmpty()) {
            return result;
        }
        // 批量获取所有任务的进度
        List<StudentTaskProgress> allProgress = progressService.list(userId, null, mode);
        Map<UUID, StudentTaskProgress> progressMap = allProgress.stream()
                .filter(p -> p.getTaskId() != null && taskIds.contains(p.getTaskId()))
                .collect(java.util.stream.Collectors.toMap(StudentTaskProgress::getTaskId, p -> p, (a, b) -> a));

        // 批量获取任务信息，用于提取 protocol 总步数
        List<TaskDTO> taskList = taskIds.stream()
                .map(id -> {
                    try {
                        return taskClient.getTaskById(id);
                    } catch (Exception e) {
                        log.warn("获取任务信息失败 taskId={}: {}", id, e.getMessage());
                        return null;
                    }
                })
                .filter(t -> t != null)
                .collect(java.util.stream.Collectors.toList());
        Map<UUID, TaskDTO> taskMap = taskList.stream()
                .collect(java.util.stream.Collectors.toMap(TaskDTO::getId, t -> t, (a, b) -> a));

        for (UUID taskId : taskIds) {
            StudentTaskProgress progress = progressMap.get(taskId);
            StandardViewBatchItemDTO item = new StandardViewBatchItemDTO();
            if (progress != null) {
                item.setCurrentStepIndex(progress.getCurrentStepIndex() != null ? progress.getCurrentStepIndex() : 0);
                item.setStatus(progress.getStatus() != null ? progress.getStatus() : "NOT_STARTED");
            } else {
                item.setCurrentStepIndex(0);
                item.setStatus("NOT_STARTED");
            }
            // 从任务的 standardStepProtocol 中提取总步数
            TaskDTO task = taskMap.get(taskId);
            int totalSteps = 0;
            if (task != null && task.getStandardStepProtocol() != null) {
                try {
                    StandardStepProtocolDTO protocol = stepValidator.parseProtocol(task, taskId);
                    totalSteps = protocol != null && protocol.getSteps() != null ? protocol.getSteps().size() : 0;
                } catch (Exception e) {
                    log.warn("解析 protocol 失败 taskId={}: {}", taskId, e.getMessage());
                }
            }
            item.setTotalSteps(totalSteps);
            result.put(taskId, item);
        }
        return result;
    }

    @Override
    public StepValidationResultDTO getStepValidationResult(UUID userId, UUID taskId, TaskDTO task, Map<String, Object> graphOverride, String mode) {
        StudentTaskProgress progress = progressService.get(userId, taskId, mode);
        if (progress == null) throw new BusinessException("standard_state_not_found", "未找到进度记录");
        if (graphOverride != null) {
            try {
                progressService.saveGraph(progress, objectMapper.writeValueAsString(graphOverride));
                progress = progressService.get(userId, taskId, mode);
            } catch (Exception e) {
                log.warn("保存图数据失败", e);
            }
        }
        return stepValidator.validateCurrentStep(progress, task);
    }

    @Override
    public void validateStep(UUID userId, UUID taskId, TaskDTO task, Map<String, Object> graphOverride, String mode) {
        StepValidationResultDTO result = getStepValidationResult(userId, taskId, task, graphOverride, mode);
        if (!result.isPassed()) throw new BusinessException("step_validation_failed", "当前步骤校验未通过");
    }

    @Override
    public StudentStandardStateDTO getStateDTO(UUID userId, UUID taskId, String mode) {
        return toStateDTO(progressService.get(userId, taskId, mode));
    }

    @Override
    public StudentTaskProgress completeStep(UUID userId, UUID taskId, TaskDTO task, Map<String, Object> graphOverride, String mode) {
        StudentTaskProgress progress = progressService.get(userId, taskId, mode);
        if (progress == null) throw new BusinessException("standard_state_not_found", "未找到进度记录");
        if (graphOverride != null) {
            try {
                progressService.saveGraph(progress, objectMapper.writeValueAsString(graphOverride));
                progress = progressService.get(userId, taskId, mode);
            } catch (Exception e) {
                log.warn("保存图数据失败", e);
            }
        }
        StandardStepProtocolDTO protocol = stepValidator.parseProtocol(task, progress.getTaskId());
        StandardStepProtocolDTO.StepDTO step = stepValidator.getCurrentStep(protocol, progress.getCurrentStepIndex());
        StepValidationResultDTO validation = stepValidator.validateCurrentStep(progress, task);
        if (!validation.isPassed()) throw new BusinessException("step_validation_failed", "当前步骤校验未通过");
        stepValidator.completeCurrentStep(progress, task, step);
        return progressService.get(userId, taskId, mode);
    }

    @Override
    public Flux<ServerSentEvent<String>> runStream(UUID userId, UUID taskId, Map<String, Object> graph,
                                                    DifyWorkflowRunRequest request, RunStreamOptions options, String mode) {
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
        StudentTaskProgress progress = progressService.getOrCreate(userId, taskId, task, mode);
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
        String executionMode = options != null ? options.getExecutionMode() : "EXPERIMENT";
        return labWorkflowExecutionService.runStream(
                difyAppId, appMode, graph, request, userId, taskId, progress.getId(), inputsForTrace, onFinally, initialConversationId, executionMode);
    }

    @Override
    public DifyWorkflowRunResponse runBlocking(UUID userId, UUID taskId, Map<String, Object> graph,
                                               DifyWorkflowRunRequest request, RunOptions options, String mode) {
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
            StudentTaskProgress progress = progressService.getOrCreate(userId, taskId, task, mode);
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
            String executionMode = options != null ? options.getExecutionMode() : "EXPERIMENT";
            return labWorkflowExecutionService.runBlocking(
                    difyAppId, appMode, graph, request, userId, taskId, progress.getId(), request.getInputs(), executionMode);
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
                                                       DifyWorkflowRunRequest request, RunStreamOptions options, String mode) {
        return runStream(userId, taskId, graph, request, options, mode);
    }

    @Override
    public Object getExecutionResult(UUID progressId) {
        StudentTaskProgress progress = progressService.getById(progressId);
        if (progress == null) throw new BusinessException("workflow_not_found", "未找到学生工作流: " + progressId);
        String lastRunId = progress.getLastRunId();
        if (lastRunId == null) throw new BusinessException("no_execution_record", "未找到该学生工作流的执行记录");
        return executionClient.getTrace(UUID.fromString(lastRunId));
    }

    @Override
    public com.agent.training.lab.core.dto.StandardRunPreflightDTO runPreflight(UUID userId) {
        String lockKey = workflowRunLockManager.lockKeyForUser(userId.toString());
        boolean lockHeld = workflowRunLockManager.isLocked(lockKey);
        boolean registered = runningWorkflowRegistry.isRunning(userId);
        com.agent.training.lab.core.dto.StandardRunPreflightDTO dto = new com.agent.training.lab.core.dto.StandardRunPreflightDTO();
        dto.setRunning(lockHeld || registered);
        return dto;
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

    private StudentStandardStateDTO toStateDTO(StudentTaskProgress p) {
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
