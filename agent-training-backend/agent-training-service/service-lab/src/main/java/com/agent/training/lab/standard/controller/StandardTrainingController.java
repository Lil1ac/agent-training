package com.agent.training.lab.standard.controller;

import com.agent.training.lab.standard.dto.*;
import com.agent.training.lab.standard.service.StandardTrainingService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import reactor.core.publisher.Flux;

import java.util.UUID;

/**
 * 标准演练模式控制器
 * 提供标准模式下的前端交互接口，包括：获取视图、保存草稿、步骤校验、完成步骤、运行工作流。
 */
@RestController
@RequestMapping("/api/standard-training")
@Slf4j
public class StandardTrainingController {

    @Autowired
    private StandardTrainingService standardTrainingService;

    /**
     * 获取标准演练的完整视图数据
     * 前端加载标准模式页面时调用此接口，一次性获取所有必要信息（任务详情、Step Protocol、当前进度状态）。
     */
    @GetMapping("/view")
    public StandardTrainingViewDTO getView(@RequestParam("userId") UUID userId,
                                           @RequestParam("taskId") UUID taskId) {
        return standardTrainingService.getView(userId, taskId);
    }

    /**
     * 保存图数据草稿
     * 当用户在画布上进行编辑（添加/删除节点、连线）时调用，用于实时保存进度。
     * 注意：此操作不触发任何业务规则校验。
     */
    @PostMapping("/state/save-graph")
    public StudentStandardStateDTO saveGraph(@RequestBody SaveStandardGraphRequest request) {
        return standardTrainingService.saveGraph(request);
    }

    /**
     * 学生提交任务
     * 将进度状态从进行中更新为已提交。要求当前为进行中、步骤完成且至少执行过一次工作流。
     */
    @PostMapping("/state/submit")
    public void submitTask(@RequestBody SubmitTaskRequest request) {
        if (request == null || request.getUserId() == null || request.getTaskId() == null) {
            throw new IllegalArgumentException("userId、taskId 不能为空");
        }
        standardTrainingService.submitTask(request.getUserId(), request.getTaskId());
    }

    /**
     * 校验当前步骤
     * 用户点击"校验本步"按钮时调用。
     * 系统会根据当前所处的步骤索引 (CurrentStepIndex) 加载对应的校验规则，对当前的图数据进行检查。
     */
    @PostMapping("/step/validate")
    public StepValidationResultDTO validateCurrentStep(@RequestBody StepActionRequest request) {
        return standardTrainingService.validateCurrentStep(request);
    }

    /**
     * 完成当前步骤并进入下一步
     * 用户点击"下一步"按钮时调用。
     * 只有当 validateCurrentStep 通过时，此接口才会执行成功，并更新用户的进度状态 (CompletedSteps, CurrentStepIndex)。
     */
    @PostMapping("/step/complete")
    public StudentStandardStateDTO completeCurrentStep(@RequestBody StepActionRequest request) {
        return standardTrainingService.completeCurrentStep(request);
    }

    /**
     * 发起流式运行前预检：由后端根据 Redis 运行锁与运行中登记判断是否已有进行中的实验。
     * 客户端应在 POST /run/stream 等前先调用，若为 running=true 则提示用户且勿发起 SSE，避免 500 与控制台噪声。
     */
    @GetMapping("/run/preflight")
    public StandardRunPreflightDTO runPreflight(@RequestParam("userId") UUID userId) {
        return standardTrainingService.runPreflight(userId);
    }

    /**
     * 运行标准演练工作流 (SSE 流式)
     * 只有当所有步骤都完成后才允许调用。
     * 直接调用发布态 Dify App 执行工作流，并以 Server-Sent Events (SSE) 格式返回流式结果。
     */
    @PostMapping(value = "/run/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<Flux<ServerSentEvent<String>>> runStandardStream(@RequestBody RunStandardRequest request) {
        if (request == null || request.getUserId() == null || request.getTaskId() == null) {
            return ResponseEntity.badRequest().build();
        }
        return sseResponse(standardTrainingService.runStream(request));
    }

    /**
     * 调试模式运行 (SSE)：支持断点，命中断点时发送 debug_paused 并暂停，客户端可调用 POST /run/resume 继续。
     */
    @PostMapping(value = "/run/debug-stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<Flux<ServerSentEvent<String>>> runDebugStream(@RequestBody RunDebugRequest request) {
        return sseResponse(standardTrainingService.runDebugStream(request));
    }

    /**
     * 查询当前调试会话状态（RUNNING / PAUSED / COMPLETED）。
     */
    @GetMapping("/run/debug-state")
    public DebugStateDTO getDebugState(@RequestParam("sessionId") UUID sessionId) {
        return standardTrainingService.getDebugState(sessionId);
    }

    /**
     * 从暂停恢复：将缓冲事件推送给客户端并继续执行。
     */
    @PostMapping("/run/resume")
    public void resumeDebug(@RequestBody ResumeDebugRequest request) {
        if (request == null || request.getSessionId() == null) {
            throw new IllegalArgumentException("sessionId 不能为空");
        }
        standardTrainingService.resumeDebug(request.getSessionId());
    }

    /**
     * 只运行下一个节点：从暂停恢复，执行完下一个节点后再次暂停。
     */
    @PostMapping("/run/step-next")
    public void stepNextDebug(@RequestBody ResumeDebugRequest request) {
        if (request == null || request.getSessionId() == null) {
            throw new IllegalArgumentException("sessionId 不能为空");
        }
        standardTrainingService.stepNextDebug(request.getSessionId());
    }

    /**
     * 按执行记录查询快照列表（用于回溯时选择节点）。
     */
    @GetMapping("/snapshots")
    public java.util.List<com.agent.training.execution.dto.ExecutionSnapshotDTO> listSnapshots(
            @RequestParam("traceId") UUID traceId) {
        return standardTrainingService.listSnapshots(traceId);
    }

    /**
     * 回溯到指定快照节点并用快照/修改后的 inputs 重新执行工作流（SSE 流式）。
     */
    @PostMapping(value = "/run/rollback-stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<Flux<ServerSentEvent<String>>> rollbackStream(@RequestBody RollbackRequest request) {
        return sseResponse(standardTrainingService.rollbackStream(request));
    }

    /**
     * 影子执行：并发跑两组输入，返回 shadow_result 事件（含 branchA、branchB）。
     */
    @PostMapping(value = "/run/shadow-stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<Flux<ServerSentEvent<String>>> runShadowStream(@RequestBody ShadowRunRequest request) {
        return sseResponse(standardTrainingService.runShadowStream(request));
    }

    /**
     * 停止正在运行的流式任务。
     * 请求体需包含 userId、taskId、difyTaskId（从 SSE 事件中的 task_id 获取）。
     */
    @PostMapping("/run/stop")
    public void stopRun(@RequestBody StopRunRequest request) {
        if (request == null || request.getUserId() == null || request.getTaskId() == null
                || request.getDifyTaskId() == null || request.getDifyTaskId().isBlank()) {
            throw new IllegalArgumentException("userId、taskId、difyTaskId 不能为空");
        }
        standardTrainingService.stopRun(request.getUserId(), request.getTaskId(), request.getDifyTaskId());
    }

    /**
     * 上传文件到 Dify，返回 { id: upload_file_id } 供 run 时 inputs 中文件变量使用。
     */
    @PostMapping(value = "/run/upload-file", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public UploadFileResponseDTO uploadFile(
            @RequestParam("file") MultipartFile file,
            @RequestParam("userId") UUID userId,
            @RequestParam("taskId") UUID taskId) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("file 不能为空");
        }
        String id = standardTrainingService.uploadFile(taskId, userId, file.getResource());
        return new UploadFileResponseDTO(id);
    }

    /**
     * 获取 Dify 应用信息（info + site），用于标准演练页或任务详情展示 name、description、custom_disclaimer 等。
     */
    @GetMapping("/app-info")
    public AppInfoViewDTO getAppInfo(@RequestParam("taskId") UUID taskId) {
        return standardTrainingService.getAppInfo(taskId);
    }

    /**
     * 重置演练状态
     * 清除当前进度，下次进入时将从头开始。
     */
    @PostMapping("/reset")
    public void resetState(@RequestBody ResetStandardStateRequest request) {
        if (request == null || request.getUserId() == null || request.getTaskId() == null) {
            throw new IllegalArgumentException("userId/taskId 不能为空");
        }
        standardTrainingService.resetState(request.getUserId(), request.getTaskId());
    }

    private ResponseEntity<Flux<ServerSentEvent<String>>> sseResponse(Flux<ServerSentEvent<String>> flux) {
        return ResponseEntity.ok()
                .header("X-Accel-Buffering", "no")
                .header("Cache-Control", "no-cache, no-store, no-transform")
                .header("Connection", "keep-alive")
                .contentType(MediaType.TEXT_EVENT_STREAM)
                .body(flux);
    }
}
