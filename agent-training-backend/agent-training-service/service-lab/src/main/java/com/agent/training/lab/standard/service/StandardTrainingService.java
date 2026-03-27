package com.agent.training.lab.standard.service;

import com.agent.training.execution.dto.ExecutionSnapshotDTO;
import com.agent.training.lab.standard.dto.*;
import org.springframework.core.io.Resource;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.UUID;

public interface StandardTrainingService {
    StandardTrainingViewDTO getView(UUID userId, UUID taskId);

    StudentStandardStateDTO saveGraph(SaveStandardGraphRequest request);

    StepValidationResultDTO validateCurrentStep(StepActionRequest request);

    StudentStandardStateDTO completeCurrentStep(StepActionRequest request);

    Flux<ServerSentEvent<String>> runStream(RunStandardRequest request);

    /**
     * 调试模式运行：支持断点，命中断点时暂停并发送 debug_paused，客户端可调用 resume 继续。
     */
    Flux<ServerSentEvent<String>> runDebugStream(RunDebugRequest request);

    /**
     * 查询当前调试会话状态。
     */
    DebugStateDTO getDebugState(UUID sessionId);

    /**
     * 从暂停恢复：将缓冲事件推送给客户端并继续转发后续事件。
     */
    void resumeDebug(UUID sessionId);

    /**
     * 只运行下一个节点：从暂停恢复，执行完下一个 node_finished 后再次暂停。
     */
    void stepNextDebug(UUID sessionId);

    /**
     * 停止正在运行的流式任务（调用 Dify POST /workflows/tasks/:task_id/stop）。
     */
    void stopRun(UUID userId, UUID taskId, String difyTaskId);

    /**
     * 上传文件到 Dify，返回 upload_file_id 供 run 时 inputs 引用。
     */
    String uploadFile(UUID taskId, UUID userId, Resource fileResource);

    /**
     * 获取 Dify 应用信息（info + site），用于标准演练页或任务详情展示 name、description、custom_disclaimer 等。
     */
    AppInfoViewDTO getAppInfo(UUID taskId);

    void resetState(UUID userId, UUID taskId);

    /**
     * 学生提交任务：将进度状态从 IN_PROGRESS 更新为 SUBMITTED。
     * 要求当前状态为 IN_PROGRESS，且满足业务规则（标准模式需步骤完成、至少一次 run）。
     */
    void submitTask(UUID userId, UUID taskId);

    /**
     * 按执行记录查询快照列表（用于回溯时选择节点）。
     */
    List<ExecutionSnapshotDTO> listSnapshots(UUID traceId);

    /**
     * 回溯到指定快照节点并用快照/修改后的 inputs 重新执行工作流。
     */
    Flux<ServerSentEvent<String>> rollbackStream(RollbackRequest request);

    /**
     * 影子执行：并发跑两组输入，收集结果后返回 shadow_result 事件（并保存两条 trace，comparison_group_id 相同）。
     */
    Flux<ServerSentEvent<String>> runShadowStream(ShadowRunRequest request);

    /**
     * 发起流式运行前预检：若 {@link StandardRunPreflightDTO#isRunning()} 为 true，客户端应提示并勿再 POST SSE。
     */
    StandardRunPreflightDTO runPreflight(UUID userId);
}

