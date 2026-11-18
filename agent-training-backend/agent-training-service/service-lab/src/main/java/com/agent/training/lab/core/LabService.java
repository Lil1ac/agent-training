package com.agent.training.lab.core;

import com.agent.training.lab.common.runtime.WorkflowRun;
import com.agent.training.lab.core.dto.LabRunRequest;
import com.agent.training.lab.core.dto.LabStateDTO;
import com.agent.training.lab.core.dto.*;
import com.agent.training.workflow.dto.StudentWorkflowDTO;
import org.springframework.core.io.Resource;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 统一的实训服务接口（合并 StandardTrainingService + StudentWorkflowService）
 */
public interface LabService {

    // ========== 视图与状态 ==========

    /**
     * 获取标准视图（仅 standard 模式）
     */
    StandardTrainingViewDTO getView(UUID userId, UUID taskId, String mode);

    /**
     * 批量获取视图（仅 standard 模式）
     */
    Map<UUID, StandardViewBatchItemDTO> getViewBatch(UUID userId, List<UUID> taskIds, String mode);

    /**
     * 获取或创建工作流（两模式通用）
     */
    LabStateDTO getOrCreateWorkflow(UUID userId, UUID taskId, String mode);

    /**
     * 保存工作流（两模式通用）
     */
    LabStateDTO saveWorkflow(UUID userId, UUID taskId, Object graphData, String mode);

    // ========== 执行 ==========

    /**
     * 流式执行（两模式通用）
     */
    Flux<ServerSentEvent<String>> runStream(UUID userId, UUID taskId, LabRunRequest request, String mode);

    /**
     * 聊天流式执行（两模式通用）
     */
    Flux<ServerSentEvent<String>> runChatStream(UUID userId, UUID taskId, LabRunRequest request, String mode);

    /**
     * 阻塞执行（仅 experiment 模式）
     */
    LabStateDTO runBlocking(UUID userId, UUID taskId, LabRunRequest request, String mode);

    // ========== 标准模式特有 ==========

    /**
     * 校验当前步骤（仅 standard 模式）
     */
    StepValidationResultDTO validateCurrentStep(UUID userId, UUID taskId, Object graphOverride, String mode);

    /**
     * 完成当前步骤（仅 standard 模式）
     */
    LabStateDTO completeCurrentStep(UUID userId, UUID taskId, Object graphOverride, String mode);

    /**
     * 提交任务（仅 standard 模式）
     */
    void submitTask(UUID userId, UUID taskId, String mode, Map<String, Object> graph);

    WorkflowRun.Receipt getRunReceipt(UUID userId, UUID runId, String mode);

    /**
     * 重置状态（两模式通用）
     */
    void resetState(UUID userId, UUID taskId, String mode);

    // ========== 工具 ==========

    WorkflowRun.Receipt stopRun(UUID userId, UUID runId, String mode);

    String uploadFile(UUID taskId, UUID userId, Resource fileResource);

    AppInfoViewDTO getAppInfo(UUID taskId);

    StandardRunPreflightDTO runPreflight(UUID userId);

    // ========== 实验模式特有 ==========

    List<StudentWorkflowDTO> listWorkflows(UUID userId, UUID taskId, String mode);

    LabStateDTO getWorkflowById(UUID id);

    boolean deleteWorkflow(UUID id);

    LabStateDTO getExecutionResult(UUID id);
}
