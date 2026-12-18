package com.agent.training.lab.core;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.lab.common.console.LabWorkflowExecutionService;
import com.agent.training.lab.common.progress.StudentTaskProgressConverter;
import com.agent.training.lab.common.progress.TaskProgressStatus;
import com.agent.training.lab.common.progress.entity.StudentTaskProgress;
import com.agent.training.lab.common.progress.service.StudentTaskProgressService;
import com.agent.training.lab.common.runtime.WorkflowRun;
import com.agent.training.lab.common.runtime.WorkflowRunKey;
import com.agent.training.lab.common.runtime.WorkflowRunStore;
import com.agent.training.lab.common.runtime.WorkflowRunStopService;
import com.agent.training.lab.core.service.LabWorkflowService;
import com.agent.training.lab.common.step.StandardStepValidator;
import com.agent.training.lab.core.dto.LabRunRequest;
import com.agent.training.lab.core.dto.LabStateDTO;
import com.agent.training.lab.core.dto.*;
import com.agent.training.lab.core.evaluation.MeetingNotesEvaluationStore;
import com.agent.training.lab.core.evaluation.MeetingNotesEvaluation.Kind;
import com.agent.training.task.client.TaskClient;
import com.agent.training.task.dto.TaskDTO;
import com.agent.training.workflow.dto.StudentWorkflowDTO;


import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.Resource;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import reactor.core.publisher.Flux;

import com.agent.training.lab.exam.ExamWorkspace;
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
    private final StandardStepValidator stepValidator;
    private final ObjectMapper objectMapper;
    private final StudentTaskProgressConverter progressConverter;
    private final WorkflowRunStore runStore;
    private final LabWorkflowExecutionService executionService;
    private final WorkflowRunStopService stopService;
    private final MeetingNotesEvaluationStore evaluations;
    private final com.agent.training.lab.common.runtime.NodeCapabilities nodes;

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
        TaskDTO task = ExamWorkspace.resolve(taskId, () -> taskClient.getTaskById(taskId));
        StudentTaskProgress progress = labWorkflowService.getOrCreateProgress(userId, taskId, task, mode);
        LabStateDTO dto = progressConverter.toLabStateDTO(progress);
        if (Boolean.TRUE.equals(progressService.isGraphEmpty(progress.getGraphData())) && task != null && task.getTemplateGraph() != null) {
            dto.setGraphData(task.getTemplateGraph());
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
        TaskDTO task = ExamWorkspace.resolve(taskId, () -> taskClient.getTaskById(taskId));
        if (task == null) throw new BusinessException("task_not_found", "未找到任务: " + taskId);

        StudentTaskProgress progress = progressService.getForUpdate(userId, taskId, mode);
        if (progress == null) {
            labWorkflowService.getOrCreateProgress(userId, taskId, task, mode);
            progress = progressService.getForUpdate(userId, taskId, mode);
        }
        progress.requireTaskVersion(task);
        if ("standard".equals(mode)) stepValidator.requireCurrentProtocol(progress, task);
        // 未完成的草稿可以缺连线，格式必须是平台画布对象。
        if (!(graphData instanceof Map<?, ?>)) throw new BusinessException("bad_graph_data", "请提交工作流对象");
        String graphJson = writeAsStringOrNull(graphData);
        labWorkflowService.saveGraph(progress, graphJson);
        return progressConverter.toLabStateDTO(labWorkflowService.getProgress(userId, taskId, mode));
    }

    // ========== 执行 ==========

    @Override
    public Flux<ServerSentEvent<String>> runStream(UUID userId, UUID taskId, LabRunRequest request, String mode) {
        if (userId == null || taskId == null) {
            return Flux.error(new IllegalArgumentException("userId/taskId 不能为空"));
        }
        WorkflowRunKey key = WorkflowRunKey.from(request, "workflow-stream", objectMapper);
        WorkflowRun existingRun = findRunForReplay(userId, taskId, mode, request, key);
        if (existingRun != null) {
            return executionService.replayStream(existingRun);
        }
        return labWorkflowService.runStream(userId, taskId, request, mode, key);
    }

    @Override
    public Flux<ServerSentEvent<String>> runChatStream(UUID userId, UUID taskId, LabRunRequest request, String mode) {
        if (userId == null || taskId == null) {
            return Flux.error(new IllegalArgumentException("userId/taskId 不能为空"));
        }
        WorkflowRunKey key = WorkflowRunKey.from(request, "chat-stream", objectMapper);
        WorkflowRun existingRun = findRunForReplay(userId, taskId, mode, request, key);
        if (existingRun != null) {
            return executionService.replayStream(existingRun);
        }
        return labWorkflowService.runStream(userId, taskId, request, mode, key);
    }

    @Override
    public LabStateDTO runBlocking(UUID userId, UUID taskId, LabRunRequest request, String mode) {
        if (userId == null || taskId == null) {
            throw new BusinessException("bad_request", "userId/taskId 不能为空");
        }
        WorkflowRunKey key = WorkflowRunKey.from(request, "blocking", objectMapper);
        WorkflowRun existingRun = findRunForReplay(userId, taskId, mode, request, key);
        if (existingRun != null) {
            return blockingState(userId, taskId, mode, executionService.replayBlocking(existingRun));
        }
        return blockingState(userId, taskId, mode, labWorkflowService.runBlocking(userId, taskId, request, mode, key));
    }

    private LabStateDTO blockingState(UUID userId, UUID taskId, String mode, WorkflowRun.BlockingResult result) {
        var res = result.response();
        String status = res.getStatus() != null ? res.getStatus().toUpperCase() : "FAILED";
        if ("FAILED".equals(status)) {
            throw new BusinessException("execution_failed", res.getError() != null ? res.getError() : "工作流执行失败");
        }
        StudentTaskProgress progress = labWorkflowService.getProgress(userId, taskId, mode);
        LabStateDTO state = progressConverter.toLabStateDTO(progress);
        if (state == null) {
            state = new LabStateDTO();
        }
        state.setRunId(result.runId());
        state.setAuditDelivered(getRunReceipt(userId, result.runId(), mode).auditDelivered());
        return state;
    }

    private WorkflowRun findRunForReplay(UUID userId, UUID taskId, String mode, LabRunRequest request,
                                         WorkflowRunKey key) {
        return request.getRequestId() == null ? null : runStore.findExisting(userId, taskId, mode, key);
    }

    @Override
    public WorkflowRun.Receipt getRunReceipt(UUID userId, UUID runId, String mode) {
        WorkflowRun run = runStore.find(runId, userId, mode);
        if (run == null) {
            throw new BusinessException("run_not_found", "未找到运行单");
        }
        return run.receipt();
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
        return progressConverter.toLabStateDTO(labWorkflowService.getProgress(userId, taskId, mode));
    }

    @Override
    @Transactional
    public void submitTask(UUID userId, UUID taskId, String mode, Map<String, Object> graph) {
        if (userId == null || taskId == null) throw new BusinessException("bad_request", "userId/taskId 不能为空");
        TaskDTO task = getTaskOrThrow(taskId);
        if ("experiment".equals(mode) && task.getPractice() != null) {
            throw new BusinessException("use_practice_submit", "请在题库提交评测，评测后可以继续修改");
        }
        StudentTaskProgress progress = progressService.getForUpdate(userId, taskId, mode);
        if (progress == null) throw new BusinessException("progress_not_found", "未找到该任务的进度记录");
        progress.requireTaskVersion(task);
        stepValidator.requireCurrentProtocol(progress, task);
        String status = progress.getStatus();
        if (TaskProgressStatus.SUBMITTED.equals(status)) {
            return;
        }
        if (!TaskProgressStatus.IN_PROGRESS.equals(status)) {
            throw new BusinessException("invalid_status", "请先开始任务后再提交");
        }
        if (!stepValidator.canRun(progress, task)) {
            throw new BusinessException("steps_not_completed", "请先完成所有步骤引导后再提交");
        }
        if (graph != null && !runStore.matchesSavedGraph(progress.getId(), writeAsStringOrNull(graph))) {
            throw new BusinessException("submission_graph_changed", "当前图已修改，请用当前图成功运行后再提交");
        }
        WorkflowRun run = runStore.latestForGraph(progress);
        if (run == null || run.status() != WorkflowRun.Status.SUCCEEDED) {
            throw new BusinessException("submission_requires_success", "当前图版本的最近一次运行须成功后才能提交");
        }
        if (run.baseRunId() != null) {
            throw new BusinessException("submission_requires_full_run", "增量试跑仅用于调试，请完整运行成功后再交卷");
        }
        progressService.markSubmitted(progress, run.id());
        runStore.recordSubmission(run.id());
        if ("standard".equals(mode)) {
            // 交卷与题型一起登记，后台只使用交卷绑定的已发布版本。
            if (Boolean.TRUE.equals(task.getGenericGradingEnabled())) {
                evaluations.enqueue(run.id(), Kind.GENERIC);
            } else if (Boolean.TRUE.equals(task.getKnowledgeQaGradingEnabled())) {
                evaluations.enqueue(run.id(), Kind.KNOWLEDGE_QA);
            } else if (Boolean.TRUE.equals(task.getMeetingNotesGradingEnabled())) {
                evaluations.enqueue(run.id());
            }
        }
        log.info("已提交实训 userId={}, taskId={}, runId={}, graphRevision={}",
                userId, taskId, run.id(), run.graphRevision());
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
    public WorkflowRun.Receipt stopRun(UUID userId, UUID runId, String mode) {
        return stopService.request(userId, runId, mode);
    }

    @Override
    public String uploadFile(UUID taskId, UUID userId, Resource fileResource) {
        if (taskId == null || userId == null || fileResource == null) {
            throw new BusinessException("bad_request", "taskId、userId、file 不能为空且文件需有效");
        }
        getTaskOrThrow(taskId);
        try (var stream = fileResource.getInputStream()) {
            int max = 10 * 1024 * 1024;
            byte[] bytes = stream.readNBytes(max + 1);
            if (bytes.length == 0 || bytes.length > max) throw new BusinessException("bad_request", "请上传 10 MB 以内的非空附件");
            return nodes.upload(userId, taskId, fileResource.getFilename(), bytes).toString();
        } catch (java.io.IOException failed) {
            throw new BusinessException("bad_request", "无法读取附件");
        } catch (com.agent.training.lab.common.runtime.dag.WorkflowDag.NodeFailure | IllegalArgumentException failed) {
            throw new BusinessException("attachment_unavailable", "附件未能保存，请检查格式、正文长度（最多 12000 字符）和上传配额");
        }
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
    public List<StudentWorkflowDTO> listWorkflows(UUID userId, UUID taskId, String mode) {
        return labWorkflowService.listProgress(userId, taskId, mode).stream()
                .map(progressConverter::toStudentWorkflowDTO)
                .toList();
    }

    @Override
    public LabStateDTO getWorkflowById(UUID id) {
        StudentTaskProgress progress = labWorkflowService.getProgressById(id);
        if (progress == null || !Objects.equals(progress.getExamId(), ExamWorkspace.id()))
            throw new BusinessException("workflow_not_found", "未找到学生工作流: " + id);
        return progressConverter.toLabStateDTO(progress);
    }

    @Override
    public boolean deleteWorkflow(UUID id) {
        return labWorkflowService.removeProgress(id);
    }

    @Override
    public LabStateDTO getExecutionResult(UUID id) {
        StudentTaskProgress progress = labWorkflowService.getProgressById(id);
        if (progress == null || !Objects.equals(progress.getExamId(), ExamWorkspace.id()))
            throw new BusinessException("workflow_not_found", "未找到学生工作流: " + id);
        String lastRunId = progress.getLastRunId();
        if (lastRunId == null) throw new BusinessException("no_execution_record", "未找到该学生工作流的执行记录");
        labWorkflowService.getExecutionResult(progress.getId());
        return progressConverter.toLabStateDTO(progress);
    }

    // ========== Helper Methods ==========

    private TaskDTO getTaskOrThrow(UUID taskId) {
        TaskDTO task = ExamWorkspace.resolve(taskId, () -> taskClient.getTaskById(taskId));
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

}
