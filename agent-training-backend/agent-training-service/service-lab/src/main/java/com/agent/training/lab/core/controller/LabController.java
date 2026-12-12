package com.agent.training.lab.core.controller;

import com.agent.training.lab.common.runtime.WorkflowRun;
import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.auth.RequestIdentity;
import com.agent.training.lab.core.LabService;
import com.agent.training.lab.core.dto.LabRunRequest;
import com.agent.training.lab.core.dto.LabStateDTO;
import com.agent.training.lab.core.dto.*;
import com.agent.training.workflow.dto.StudentWorkflowDTO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.Map;
import com.agent.training.lab.exam.ExamWorkspace;
import java.util.UUID;

/**
 * 统一的实训控制器（合并 StandardTrainingController + StudentWorkflowController）
 * 路由：/api/lab/{mode}/*
 */
@RestController
@RequestMapping({"/api/lab", "/api/lab/tests/{examId}/work/{examTaskId}", "/api/lab/exams/{examId}/work/{examTaskId}"})
@RequiredArgsConstructor
@Slf4j
@Tag(name = "实训", description = "学生实验Workflow执行")
public class LabController {

    private final LabService labService;
    private final com.agent.training.lab.core.validation.LabTaskAuthorization taskAuthorization;

    // ========== 视图与状态 ==========

    /**
     * 获取视图（standard 模式）
     */
    @Operation(summary = "获取视图")
    @GetMapping("/{mode}/view")
    public StandardTrainingViewDTO getView(@PathVariable("mode") String mode,
                                           @RequestParam("userId") UUID userId,
                                           @RequestParam("taskId") UUID taskId) {
        taskAuthorization.authorize(taskId);
        return labService.getView(RequestIdentity.current().self(userId), taskId, mode);
    }

    /**
     * 批量获取视图（standard 模式）
     */
    @Operation(summary = "批量获取视图")
    @PostMapping("/{mode}/view/batch")
    public Map<UUID, StandardViewBatchItemDTO> getViewBatch(@PathVariable("mode") String mode,
                                                             @RequestBody StandardViewBatchRequest request) {
        taskAuthorization.authorize(request.getTaskIds());
        return labService.getViewBatch(RequestIdentity.current().self(request.getUserId()), request.getTaskIds(), mode);
    }

    /**
     * 获取或创建工作流（两模式通用）
     */
    @Operation(summary = "获取或创建工作流")
    @GetMapping("/{mode}/workflow")
    public LabStateDTO getOrCreateWorkflow(@PathVariable("mode") String mode,
                                            @RequestParam("userId") UUID userId,
                                            @RequestParam("taskId") UUID taskId) {
        taskAuthorization.authorize(taskId);
        return labService.getOrCreateWorkflow(RequestIdentity.current().self(userId), taskId, mode);
    }

    /**
     * 保存工作流（两模式通用）
     */
    @Operation(summary = "保存工作流")
    @PostMapping("/{mode}/workflow")
    public LabStateDTO saveWorkflow(@PathVariable("mode") String mode,
                                     @RequestBody LabStateDTO request) {
        taskAuthorization.authorize(request.getTaskId());
        return labService.saveWorkflow(RequestIdentity.current().self(request.getUserId()), request.getTaskId(), request.getGraphData(), mode);
    }

    /**
     * 删除工作流（两模式通用）
     */
    @Operation(summary = "删除工作流")
    @DeleteMapping("/{mode}/workflow/{id}")
    public Boolean deleteWorkflow(@PathVariable("mode") String mode,
                                  @PathVariable("id") UUID id) {
        RequestIdentity.current().requireOwner(workflowInMode(id, mode).getUserId());
        return labService.deleteWorkflow(id);
    }

    /**
     * 重置状态（两模式通用）
     */
    @Operation(summary = "重置状态")
    @PostMapping("/{mode}/reset")
    public void resetState(@PathVariable("mode") String mode,
                           @RequestParam("userId") UUID userId,
                           @RequestParam("taskId") UUID taskId) {
        taskAuthorization.authorize(taskId);
        labService.resetState(RequestIdentity.current().self(userId), taskId, mode);
    }

    // ========== 执行 ==========

    /**
     * 提交任务（standard 模式）
     */
    @Operation(summary = "提交任务")
    @PostMapping("/{mode}/submit")
    public void submitTask(@PathVariable("mode") String mode,
                           @RequestParam("taskId") UUID taskId,
                           @RequestBody(required = false) Map<String, Object> graph) {
        taskAuthorization.authorize(taskId);
        labService.submitTask(RequestIdentity.current().self(null), taskId, mode, graph);
    }

    /**
     * 校验当前步骤（standard 模式）
     */
    @Operation(summary = "校验当前步骤")
    @PostMapping("/{mode}/step/validate")
    public StepValidationResultDTO validateStep(@PathVariable("mode") String mode,
                                                @RequestBody StepActionRequest request) {
        taskAuthorization.authorize(request.getTaskId());
        return labService.validateCurrentStep(RequestIdentity.current().self(request.getUserId()), request.getTaskId(), request.getGraphData(), mode);
    }

    /**
     * 完成当前步骤（standard 模式）
     */
    @Operation(summary = "完成当前步骤")
    @PostMapping("/{mode}/step/complete")
    public LabStateDTO completeStep(@PathVariable("mode") String mode,
                                    @RequestBody StepActionRequest request) {
        taskAuthorization.authorize(request.getTaskId());
        return labService.completeCurrentStep(RequestIdentity.current().self(request.getUserId()), request.getTaskId(), request.getGraphData(), mode);
    }

    /**
     * 预检（standard 模式）
     */
    @Operation(summary = "预检运行")
    @GetMapping("/{mode}/run/preflight")
    public StandardRunPreflightDTO runPreflight(@PathVariable("mode") String mode,
                                                 @RequestHeader("X-User-Id") UUID userId) {
        return labService.runPreflight(userId);
    }

    @Operation(summary = "查询自己的运行单")
    @GetMapping("/{mode}/runs/{runId}")
    public WorkflowRun.Receipt getRunReceipt(@PathVariable String mode, @PathVariable UUID runId,
                                             @RequestHeader("X-User-Id") UUID userId) {
        return labService.getRunReceipt(userId, runId, mode);
    }

    /**
     * 流式执行（两模式通用）
     */
    @Operation(summary = "流式执行")
    @PostMapping(value = "/{mode}/execute/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<Flux<ServerSentEvent<String>>> executeStream(@PathVariable("mode") String mode,
                                                                       @RequestHeader("X-User-Id") UUID userId,
                                                                       @RequestBody LabRunRequest request) {
        // 运行身份由网关验证 JWT 后注入，避免客户端替换请求体中的学生 ID。
        taskAuthorization.authorize(request.getTaskId());
        var exam = ExamWorkspace.current();
        return sseResponse(Flux.defer(() -> ExamWorkspace.call(exam, () -> labService.runStream(userId, request.getTaskId(), request, mode))));
    }

    /**
     * 聊天流式执行（两模式通用）
     */
    @Operation(summary = "聊天流式执行")
    @PostMapping(value = "/{mode}/execute/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<Flux<ServerSentEvent<String>>> executeChatStream(@PathVariable("mode") String mode,
                                                                           @RequestHeader("X-User-Id") UUID userId,
                                                                           @RequestBody LabRunRequest request) {
        taskAuthorization.authorize(request.getTaskId());
        var exam = ExamWorkspace.current();
        return sseResponse(Flux.defer(() -> ExamWorkspace.call(exam, () -> labService.runChatStream(userId, request.getTaskId(), request, mode))));
    }

    /**
     * 阻塞执行（两模式通用）
     */
    @Operation(summary = "阻塞执行")
    @PostMapping("/{mode}/execute")
    public LabStateDTO execute(@PathVariable("mode") String mode,
                               @RequestHeader("X-User-Id") UUID userId,
                               @RequestBody LabRunRequest request) {
        taskAuthorization.authorize(request.getTaskId());
        return labService.runBlocking(userId, request.getTaskId(), request, mode);
    }

    /**
     * 停止运行
     */
    @Operation(summary = "停止运行")
    @PostMapping("/{mode}/runs/{runId}/stop")
    public WorkflowRun.Receipt stopRun(@PathVariable("mode") String mode,
                         @RequestHeader("X-User-Id") UUID userId,
                         @PathVariable UUID runId) {
        return labService.stopRun(userId, runId, mode);
    }

    /**
     * 上传文件
     */
    @Operation(summary = "上传文件")
    @PostMapping(value = "/{mode}/run/upload-file", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public UploadFileResponseDTO uploadFile(@PathVariable("mode") String mode,
                                            @RequestParam("file") MultipartFile file,
                                            @RequestHeader("X-User-Id") UUID userId,
                                            @RequestParam("taskId") UUID taskId) {
        taskAuthorization.authorize(taskId);
        String id = labService.uploadFile(taskId, userId, file.getResource());
        return new UploadFileResponseDTO(id);
    }

    /**
     * 获取应用信息
     */
    @Operation(summary = "获取应用信息")
    @GetMapping("/{mode}/app-info")
    public AppInfoViewDTO getAppInfo(@PathVariable("mode") String mode,
                                      @RequestParam("taskId") UUID taskId) {
        taskAuthorization.authorize(taskId);
        return labService.getAppInfo(taskId);
    }

    // ========== 查询 ==========

    /**
     * 列表（两模式通用）
     */
    @Operation(summary = "获取工作流列表")
    @GetMapping("/{mode}/list")
    public List<StudentWorkflowDTO> listWorkflows(@PathVariable("mode") String mode,
                                                   @RequestParam(required = false) UUID userId,
                                                   @RequestParam(required = false) UUID taskId) {
        return labService.listWorkflows(RequestIdentity.current().readableUser(userId), taskId, mode);
    }

    /**
     * 按 ID 获取（两模式通用）
     */
    @Operation(summary = "按ID获取工作流")
    @GetMapping("/{mode}/workflow/by-id/{id}")
    public LabStateDTO getWorkflowById(@PathVariable("mode") String mode,
                                        @PathVariable("id") UUID id) {
        LabStateDTO workflow = workflowInMode(id, mode);
        RequestIdentity.current().requireReadable(workflow.getUserId());
        return workflow;
    }

    /**
     * 获取执行结果（两模式通用）
     */
    @Operation(summary = "获取执行结果")
    @GetMapping("/{mode}/execution-result/{id}")
    public LabStateDTO getExecutionResult(@PathVariable("mode") String mode,
                                           @PathVariable("id") UUID id) {
        RequestIdentity.current().requireReadable(workflowInMode(id, mode).getUserId());
        return labService.getExecutionResult(id);
    }

    private LabStateDTO workflowInMode(UUID id, String mode) {
        LabStateDTO workflow = labService.getWorkflowById(id);
        if (workflow == null || !mode.equals(workflow.getMode())) {
            throw new BusinessException("workflow_not_found", "未找到当前模式的工作流");
        }
        return workflow;
    }

    private ResponseEntity<Flux<ServerSentEvent<String>>> sseResponse(Flux<ServerSentEvent<String>> flux) {
        Flux<ServerSentEvent<String>> safeFlux = flux.onErrorResume(BusinessException.class, e -> Flux.just(
                ServerSentEvent.<String>builder()
                        .event("error")
                        .data("{\"event\":\"error\",\"code\":\"" + escapeJson(e.getErrorCode()) + "\",\"message\":\"" + escapeJson(e.getMessage()) + "\"}")
                        .build()
        ));
        return ResponseEntity.ok()
                .header("X-Accel-Buffering", "no")
                .header("Cache-Control", "no-cache, no-store, no-transform")
                .header("Connection", "keep-alive")
                .contentType(MediaType.TEXT_EVENT_STREAM)
                .body(safeFlux);
    }

    private static String escapeJson(String raw) {
        if (raw == null) return "";
        return raw.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
