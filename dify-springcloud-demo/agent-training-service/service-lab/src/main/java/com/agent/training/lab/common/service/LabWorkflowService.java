package com.agent.training.lab.common.service;

import com.agent.training.lab.common.options.RunOptions;
import com.agent.training.lab.common.options.RunStreamOptions;
import com.agent.training.lab.common.progress.entity.StudentTaskProgress;
import com.agent.training.lab.standard.dto.StandardTrainingViewDTO;
import com.agent.training.lab.standard.dto.StudentStandardStateDTO;
import com.agent.training.lab.standard.dto.StepValidationResultDTO;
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

    StudentTaskProgress getOrCreateProgress(UUID userId, UUID taskId, TaskDTO task);

    StudentTaskProgress getProgress(UUID userId, UUID taskId);

    StudentTaskProgress getProgressById(UUID id);

    List<StudentTaskProgress> listProgress(UUID userId, UUID taskId);

    void saveGraph(StudentTaskProgress progress, String graphData);

    void saveGraph(UUID progressId, String graphData);

    void resetProgress(UUID userId, UUID taskId, TaskDTO task);

    boolean removeProgress(UUID progressId);

    StandardTrainingViewDTO getStandardView(UUID userId, UUID taskId);

    /** 返回当前步骤校验结果（不抛异常）；进度不存在时抛 BusinessException。 */
    StepValidationResultDTO getStepValidationResult(UUID userId, UUID taskId, TaskDTO task, Map<String, Object> graphOverride);

    void validateStep(UUID userId, UUID taskId, TaskDTO task, Map<String, Object> graphOverride);

    StudentTaskProgress completeStep(UUID userId, UUID taskId, TaskDTO task, Map<String, Object> graphOverride);

    /** 获取标准状态 DTO，用于标准门面返回。 */
    StudentStandardStateDTO getStandardStateDTO(UUID userId, UUID taskId);

    Flux<ServerSentEvent<String>> runStream(UUID userId, UUID taskId, Map<String, Object> graph,
                                            DifyWorkflowRunRequest request, RunStreamOptions options);

    DifyWorkflowRunResponse runBlocking(UUID userId, UUID taskId, Map<String, Object> graph,
                                       DifyWorkflowRunRequest request, RunOptions options);

    Flux<ServerSentEvent<String>> runChatStream(UUID userId, UUID taskId, Map<String, Object> graph,
                                                DifyWorkflowRunRequest request, RunStreamOptions options);

    Object getExecutionResult(UUID progressId);
}
