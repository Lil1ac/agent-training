package com.agent.training.lab.core.service.impl;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.execution.client.ExecutionClient;
import com.agent.training.lab.common.console.LabWorkflowExecutionService;
import com.agent.training.lab.common.progress.StudentTaskProgressConverter;
import com.agent.training.lab.common.progress.TaskProgressStatus;
import com.agent.training.lab.common.progress.entity.StudentTaskProgress;
import com.agent.training.lab.common.progress.service.StudentTaskProgressService;
import com.agent.training.lab.common.runtime.GraphSnapshotRunClient;
import com.agent.training.lab.common.runtime.WorkflowRun;
import com.agent.training.lab.common.runtime.WorkflowRunAdmissionService;
import com.agent.training.lab.common.runtime.WorkflowRunKey;
import com.agent.training.lab.core.service.LabWorkflowService;
import com.agent.training.lab.core.dto.LabRunRequest;
import com.agent.training.lab.common.step.StandardStepValidator;
import com.agent.training.lab.core.dto.StandardRunPreflightDTO;
import com.agent.training.lab.core.dto.StandardStepProtocolDTO;
import com.agent.training.lab.core.dto.StandardTrainingViewDTO;
import com.agent.training.lab.core.dto.StandardViewBatchItemDTO;
import com.agent.training.lab.core.dto.StepValidationResultDTO;
import com.agent.training.lab.exam.ExamWorkspace;
import com.agent.training.task.client.TaskClient;
import com.agent.training.task.dto.TaskDTO;
import com.dify.infra.console.request.DifyWorkflowRunRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Lab 工作流统一入口，负责进度、步骤校验和执行编排。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LabWorkflowServiceImpl implements LabWorkflowService {

    private final StudentTaskProgressService progressService;
    private final StandardStepValidator stepValidator;
    private final TaskClient taskClient;
    private final com.agent.training.lab.core.validation.WorkflowResourceAuthorization resourceAuthorization;
    private final WorkflowRunAdmissionService runAdmission;
    private final LabWorkflowExecutionService labWorkflowExecutionService;
    private final ExecutionClient executionClient;
    private final ObjectMapper objectMapper;
    private final StudentTaskProgressConverter progressConverter;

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

        StandardTrainingViewDTO view = new StandardTrainingViewDTO();
        view.setTaskId(taskId);
        view.setTaskName(task.getName());
        view.setTaskDescription(task.getDescription());
        view.setDifficulty(task.getDifficulty());
        view.setTaskGraphData(task.getTemplateGraph());
        view.setProtocol(protocol);
        view.setState(progressConverter.toStandardStateDTO(progress));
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
        Set<UUID> taskIdSet = new HashSet<>(taskIds);
        // 只查询当前批次任务的进度，避免用户历史进度过多时拉全量。
        List<StudentTaskProgress> allProgress = progressService.listByTaskIds(userId, taskIds, mode);
        Map<UUID, StudentTaskProgress> progressMap = allProgress.stream()
                .filter(p -> p.getTaskId() != null && taskIdSet.contains(p.getTaskId()))
                .collect(java.util.stream.Collectors.toMap(StudentTaskProgress::getTaskId, p -> p, (a, b) -> a));

        // 批量获取任务信息，用于提取 protocol 总步数
        List<TaskDTO> taskList = taskClient.getTasksByIds(taskIds);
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
            if (task != null) {
                try {
                    StandardStepProtocolDTO protocol = stepValidator.parseProtocol(task, taskId);
                    totalSteps = protocol != null && protocol.getSteps() != null ? protocol.getSteps().size() : 0;
                    item.setProtocolOutdated(progress != null && !stepValidator.isProtocolCurrent(progress, task));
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
    @org.springframework.transaction.annotation.Transactional
    public StepValidationResultDTO getStepValidationResult(UUID userId, UUID taskId, TaskDTO task, Map<String, Object> graphOverride, String mode) {
        StudentTaskProgress progress = progressService.getForUpdate(userId, taskId, mode);
        if (progress == null) throw new BusinessException("standard_state_not_found", "未找到进度记录");
        stepValidator.requireCurrentProtocol(progress, task);
        if (graphOverride != null) {
            try {
                progressService.saveGraph(progress, objectMapper.writeValueAsString(graphOverride));
                progress = progressService.get(userId, taskId, mode);
            } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
                throw new BusinessException("bad_graph_data", "图数据序列化失败");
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
    @org.springframework.transaction.annotation.Transactional
    public StudentTaskProgress completeStep(UUID userId, UUID taskId, TaskDTO task, Map<String, Object> graphOverride, String mode) {
        StudentTaskProgress progress = progressService.getForUpdate(userId, taskId, mode);
        if (progress == null) throw new BusinessException("standard_state_not_found", "未找到进度记录");
        stepValidator.requireCurrentProtocol(progress, task);
        if (graphOverride != null) {
            try {
                progressService.saveGraph(progress, objectMapper.writeValueAsString(graphOverride));
                progress = progressService.get(userId, taskId, mode);
            } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
                throw new BusinessException("bad_graph_data", "图数据序列化失败");
            }
        }
        StandardStepProtocolDTO protocol = stepValidator.parseProtocol(task, progress.getTaskId());
        StandardStepProtocolDTO.StepDTO step = stepValidator.getCurrentStep(protocol, progress.getCurrentStepIndex());
        if (!"experiment".equals(mode)) {
            StepValidationResultDTO validation = stepValidator.validateCurrentStep(progress, task);
            if (!validation.isPassed()) throw new BusinessException("step_validation_failed", "当前步骤校验未通过");
        }
        stepValidator.completeCurrentStep(progress, task, step);
        return progressService.get(userId, taskId, mode);
    }

    @Override
    public Flux<ServerSentEvent<String>> runStream(UUID userId, UUID taskId, LabRunRequest request,
                                                    String mode, WorkflowRunKey key) {
        // 每次订阅都经过受理事务，重复订阅也不能重新分发已存在的运行单。
        var exam = ExamWorkspace.current();
        return Mono.fromCallable(() -> ExamWorkspace.call(exam, () -> {
            PreparedRun prepared = prepareAndAdmit(userId, taskId, request, mode, key);
            return labWorkflowExecutionService.runStream(
                    prepared.admission(), prepared.appMode(), prepared.graph(), prepared.request(), prepared.traceInputs());
        })).subscribeOn(Schedulers.boundedElastic()).flatMapMany(stream -> stream);
    }

    @Override
    public WorkflowRun.BlockingResult runBlocking(UUID userId, UUID taskId, LabRunRequest request,
                                                   String mode, WorkflowRunKey key) {
        try {
            PreparedRun prepared = prepareAndAdmit(userId, taskId, request, mode, key);
            return labWorkflowExecutionService.runBlocking(
                    prepared.admission(), prepared.appMode(), prepared.graph(), prepared.request(), prepared.traceInputs());
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("执行工作流异常", e);
            throw new BusinessException("workflow_execution_failed", e.getMessage());
        }
    }

    /** 三种入口共用同一准备流程；运行方式只影响如何消费结果，不改变图和输入。 */
    @SuppressWarnings("unchecked")
    private PreparedRun prepareAndAdmit(UUID userId, UUID taskId, LabRunRequest request, String mode, WorkflowRunKey key) {
        TaskDTO task = getTaskOrThrow(taskId);
        Map<String, Object> graph;
        if (request.getGraph() != null && !request.getGraph().isEmpty()) {
            graph = objectMapper.convertValue(request.getGraph(), Map.class);
        } else {
            StudentTaskProgress progress = progressService.get(userId, taskId, mode);
            if (progress == null) throw new BusinessException("state_not_found", "未找到进度记录");
            try {
                graph = progress.getGraphData() == null || progress.getGraphData().isBlank() ? Map.of()
                        : objectMapper.readValue(progress.getGraphData(), Map.class);
            } catch (com.fasterxml.jackson.core.JsonProcessingException error) {
                throw new BusinessException("bad_graph_data", "保存的图数据解析失败");
            }
        }
        if (graph == null || graph.isEmpty()) throw new BusinessException("empty_graph", "当前图数据为空");
        String appMode = appMode(task);
        boolean chat = GraphSnapshotRunClient.APP_MODE_ADVANCED_CHAT.equals(appMode);
        // null 表示沿用保存值，显式空数组表示清空；图和调用者数据不共享可变容器。
        if (request.getEnvironmentVariables() != null) {
            graph.put("environment_variables", objectMapper.convertValue(request.getEnvironmentVariables(), List.class));
        }
        if (chat && request.getConversationVariables() != null) {
            graph.put("conversation_variables", objectMapper.convertValue(request.getConversationVariables(), List.class));
        }
        Map<String, Object> inputs = request.getInputs() == null ? new LinkedHashMap<>()
                : objectMapper.convertValue(request.getInputs(), Map.class);
        inputs.entrySet().removeIf(entry -> entry.getValue() == null
                || entry.getValue() instanceof String value && value.isBlank());
        if (chat) {
            inputs.remove("query");
            inputs.remove("files");
        }
        DifyWorkflowRunRequest engineRequest = new DifyWorkflowRunRequest();
        engineRequest.setInputs(inputs);
        engineRequest.setFiles(request.getFiles() == null ? Collections.emptyList()
                : objectMapper.convertValue(request.getFiles(), List.class));
        if (chat) {
            engineRequest.setQuery(request.getQuery() == null ? "" : request.getQuery());
            engineRequest.setConversationId(request.getConversationId());
            engineRequest.setParentMessageId(request.getParentMessageId());
        }
        resourceAuthorization.authorize(userId, graph);
        var admission = runAdmission.admit(userId, taskId, mode, task, graph, key,
                new com.agent.training.lab.common.runtime.WorkflowRunQueueStore.Payload(
                        appMode,engineRequest,buildInputsForTrace(engineRequest)));
        return new PreparedRun(admission, appMode, graph, engineRequest, buildInputsForTrace(engineRequest));
    }

    private record PreparedRun(WorkflowRun.Admission admission, String appMode, Map<String, Object> graph,
                               DifyWorkflowRunRequest request, Object traceInputs) {}

    @Override
    public Object getExecutionResult(UUID progressId) {
        StudentTaskProgress progress = progressService.getById(progressId);
        if (progress == null) throw new BusinessException("workflow_not_found", "未找到学生工作流: " + progressId);
        String lastRunId = progress.getLastRunId();
        if (lastRunId == null) throw new BusinessException("no_execution_record", "未找到该学生工作流的执行记录");
        return executionClient.getTrace(UUID.fromString(lastRunId));
    }

    @Override
    public StandardRunPreflightDTO runPreflight(UUID userId) {
        StandardRunPreflightDTO dto = new StandardRunPreflightDTO();
        dto.setRunning(labWorkflowExecutionService.isRunning(userId));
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
        TaskDTO task = ExamWorkspace.resolve(taskId, () -> taskClient.getTaskById(taskId));
        if (task == null) throw new BusinessException("task_not_found", "未找到任务: " + taskId);
        return task;
    }


    private static String appMode(TaskDTO task) {
        return (task.getDifyAppMode() != null && !task.getDifyAppMode().isBlank())
                ? task.getDifyAppMode() : GraphSnapshotRunClient.APP_MODE_WORKFLOW;
    }

}
