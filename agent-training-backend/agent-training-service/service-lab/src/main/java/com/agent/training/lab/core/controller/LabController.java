package com.agent.training.lab.core.controller;

import com.agent.training.common.exception.BusinessException;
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
import java.util.UUID;

/**
 * 统一的实训控制器（合并 StandardTrainingController + StudentWorkflowController）
 * 路由：/api/lab/{mode}/*
 */
@RestController
@RequestMapping("/api/lab")
@RequiredArgsConstructor
@Slf4j
@Tag(name = "实训", description = "学生实验Workflow执行")
public class LabController {

    private final LabService labService;

    // ========== 视图与状态 ==========

    /**
     * 获取视图（standard 模式）
     */
    @Operation(summary = "获取视图")
    @GetMapping("/{mode}/view")
    public StandardTrainingViewDTO getView(@PathVariable("mode") String mode,
                                           @RequestParam("userId") UUID userId,
                                           @RequestParam("taskId") UUID taskId) {
        return labService.getView(userId, taskId, mode);
    }

    /**
     * 批量获取视图（standard 模式）
     */
    @Operation(summary = "批量获取视图")
    @PostMapping("/{mode}/view/batch")
    public Map<UUID, StandardViewBatchItemDTO> getViewBatch(@PathVariable("mode") String mode,
                                                             @RequestBody StandardViewBatchRequest request) {
        return labService.getViewBatch(request.getUserId(), request.getTaskIds(), mode);
    }

    /**
     * 获取或创建工作流（两模式通用）
     */
    @Operation(summary = "获取或创建工作流")
    @GetMapping("/{mode}/workflow")
    public LabStateDTO getOrCreateWorkflow(@PathVariable("mode") String mode,
                                            @RequestParam("userId") UUID userId,
                                            @RequestParam("taskId") UUID taskId) {
        return labService.getOrCreateWorkflow(userId, taskId, mode);
    }

    /**
     * 保存工作流（两模式通用）
     */
    @Operation(summary = "保存工作流")
    @PostMapping("/{mode}/workflow")
    public LabStateDTO saveWorkflow(@PathVariable("mode") String mode,
                                     @RequestBody LabStateDTO request) {
        return labService.saveWorkflow(request.getUserId(), request.getTaskId(), request.getGraphData(), mode);
    }

    /**
     * 删除工作流（两模式通用）
     */
    @Operation(summary = "删除工作流")
    @DeleteMapping("/{mode}/workflow/{id}")
    public Boolean deleteWorkflow(@PathVariable("mode") String mode,
                                  @PathVariable("id") UUID id) {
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
        labService.resetState(userId, taskId, mode);
    }

    // ========== 执行 ==========

    /**
     * 提交任务（standard 模式）
     */
    @Operation(summary = "提交任务")
    @PostMapping("/{mode}/submit")
    public void submitTask(@PathVariable("mode") String mode,
                           @RequestParam("userId") UUID userId,
                           @RequestParam("taskId") UUID taskId) {
        labService.submitTask(userId, taskId, mode);
    }

    /**
     * 校验当前步骤（standard 模式）
     */
    @Operation(summary = "校验当前步骤")
    @PostMapping("/{mode}/step/validate")
    public StepValidationResultDTO validateStep(@PathVariable("mode") String mode,
                                                @RequestBody StepActionRequest request) {
        return labService.validateCurrentStep(request.getUserId(), request.getTaskId(), request.getGraphData(), mode);
    }

    /**
     * 完成当前步骤（standard 模式）
     */
    @Operation(summary = "完成当前步骤")
    @PostMapping("/{mode}/step/complete")
    public LabStateDTO completeStep(@PathVariable("mode") String mode,
                                    @RequestBody StepActionRequest request) {
        return labService.completeCurrentStep(request.getUserId(), request.getTaskId(), request.getGraphData(), mode);
    }

    /**
     * 预检（standard 模式）
     */
    @Operation(summary = "预检运行")
    @GetMapping("/{mode}/run/preflight")
    public StandardRunPreflightDTO runPreflight(@PathVariable("mode") String mode,
                                                 @RequestParam("userId") UUID userId) {
        return labService.runPreflight(userId);
    }

    /**
     * 流式执行（两模式通用）
     */
    @Operation(summary = "流式执行")
    @PostMapping(value = "/{mode}/execute/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<Flux<ServerSentEvent<String>>> executeStream(@PathVariable("mode") String mode,
                                                                       @RequestBody LabRunRequest request) {
        return sseResponse(labService.runStream(request.getUserId(), request.getTaskId(), request, mode));
    }

    /**
     * 聊天流式执行（两模式通用）
     */
    @Operation(summary = "聊天流式执行")
    @PostMapping(value = "/{mode}/execute/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<Flux<ServerSentEvent<String>>> executeChatStream(@PathVariable("mode") String mode,
                                                                           @RequestBody LabRunRequest request) {
        return sseResponse(labService.runChatStream(request.getUserId(), request.getTaskId(), request, mode));
    }

    /**
     * 阻塞执行（两模式通用）
     */
    @Operation(summary = "阻塞执行")
    @PostMapping("/{mode}/execute")
    public LabStateDTO execute(@PathVariable("mode") String mode,
                               @RequestBody LabRunRequest request) {
        return labService.runBlocking(request.getUserId(), request.getTaskId(), request, mode);
    }

    /**
     * 停止运行
     */
    @Operation(summary = "停止运行")
    @PostMapping("/{mode}/run/stop")
    public void stopRun(@PathVariable("mode") String mode,
                         @RequestBody StopRunRequest request) {
        labService.stopRun(request.getUserId(), request.getTaskId(), request.getDifyTaskId());
    }

    /**
     * 上传文件
     */
    @Operation(summary = "上传文件")
    @PostMapping(value = "/{mode}/run/upload-file", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public UploadFileResponseDTO uploadFile(@PathVariable("mode") String mode,
                                            @RequestParam("file") MultipartFile file,
                                            @RequestParam("userId") UUID userId,
                                            @RequestParam("taskId") UUID taskId) {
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
        return labService.listWorkflows(userId, taskId);
    }

    /**
     * 按 ID 获取（两模式通用）
     */
    @Operation(summary = "按ID获取工作流")
    @GetMapping("/{mode}/workflow/by-id/{id}")
    public LabStateDTO getWorkflowById(@PathVariable("mode") String mode,
                                        @PathVariable("id") UUID id) {
        return labService.getWorkflowById(id);
    }

    /**
     * 获取执行结果（两模式通用）
     */
    @Operation(summary = "获取执行结果")
    @GetMapping("/{mode}/execution-result/{id}")
    public LabStateDTO getExecutionResult(@PathVariable("mode") String mode,
                                           @PathVariable("id") UUID id) {
        return labService.getExecutionResult(id);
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
