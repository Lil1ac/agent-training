package com.agent.training.lab.core.service;

import com.agent.training.lab.common.options.RunOptions;
import com.agent.training.lab.common.options.RunStreamOptions;
import com.agent.training.lab.common.progress.entity.StudentTaskProgress;
import com.agent.training.lab.core.dto.StandardTrainingViewDTO;
import com.agent.training.lab.core.dto.StudentStandardStateDTO;
import com.agent.training.lab.core.dto.StepValidationResultDTO;
import com.agent.training.task.dto.TaskDTO;
import com.dify.infra.console.request.DifyWorkflowRunRequest;
import com.dify.infra.console.response.DifyWorkflowRunResponse;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Lab 工作流统一入口：进度、标准视图、步骤校验、流式/阻塞/聊天执行、执行结果。
 * 标准模式与实验台共用，通过 RunOptions / RunStreamOptions 区分分支。
 */
public interface LabWorkflowService {

    StudentTaskProgress getOrCreateProgress(UUID userId, UUID taskId, TaskDTO task, String mode);

    StudentTaskProgress getProgress(UUID userId, UUID taskId, String mode);

    StudentTaskProgress getProgressById(UUID id);

    List<StudentTaskProgress> listProgress(UUID userId, UUID taskId, String mode);

    void saveGraph(StudentTaskProgress progress, String graphData);

    void saveGraph(UUID progressId, String graphData);

    void resetProgress(UUID userId, UUID taskId, TaskDTO task, String mode);

    boolean removeProgress(UUID progressId);

    StandardTrainingViewDTO getView(UUID userId, UUID taskId, String mode);

    /**
     * 批量获取实训视图（仅进度状态），用于解决前端 N+1 查询问题。
     * 返回 Map：taskId -> StandardViewBatchItemDTO(currentStepIndex, totalSteps, status)
     */
    Map<UUID, com.agent.training.lab.core.dto.StandardViewBatchItemDTO> getViewBatch(UUID userId, List<UUID> taskIds, String mode);

    /** 返回当前步骤校验结果（不抛异常）；进度不存在时抛 BusinessException。 */
    StepValidationResultDTO getStepValidationResult(UUID userId, UUID taskId, TaskDTO task, Map<String, Object> graphOverride, String mode);

    void validateStep(UUID userId, UUID taskId, TaskDTO task, Map<String, Object> graphOverride, String mode);

    StudentTaskProgress completeStep(UUID userId, UUID taskId, TaskDTO task, Map<String, Object> graphOverride, String mode);

    /** 获取状态 DTO。 */
    StudentStandardStateDTO getStateDTO(UUID userId, UUID taskId, String mode);

    Flux<ServerSentEvent<String>> runStream(UUID userId, UUID taskId, Map<String, Object> graph,
                                            DifyWorkflowRunRequest request, RunStreamOptions options, String mode);

    DifyWorkflowRunResponse runBlocking(UUID userId, UUID taskId, Map<String, Object> graph,
                                       DifyWorkflowRunRequest request, RunOptions options, String mode);

    Flux<ServerSentEvent<String>> runChatStream(UUID userId, UUID taskId, Map<String, Object> graph,
                                                DifyWorkflowRunRequest request, RunStreamOptions options, String mode);

    Object getExecutionResult(UUID progressId);

    /** 检查用户是否正在运行工作流（用于前端 preflight 检查）。 */
    com.agent.training.lab.core.dto.StandardRunPreflightDTO runPreflight(UUID userId);
}
