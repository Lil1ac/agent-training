package com.agent.training.lab.standard.service.impl;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.execution.client.ExecutionClient;
import com.agent.training.execution.dto.ExecutionSnapshotDTO;
import com.agent.training.execution.dto.ExecutionTraceDTO;
import com.agent.training.common.workflow.stream.WorkflowStreamAuditContext;
import com.agent.training.common.workflow.stream.WorkflowStreamEventParser;
import com.agent.training.execution.stream.WorkflowStreamTraceBuilder;
import com.agent.training.lab.common.console.ConsoleDraftSyncService;
import com.agent.training.lab.common.progress.TaskProgressStatus;
import com.agent.training.lab.common.progress.entity.StudentTaskProgress;
import com.agent.training.lab.common.progress.service.StudentTaskProgressService;
import com.agent.training.lab.common.timeout.RunningWorkflowRegistry;
import com.agent.training.lab.common.service.LabWorkflowService;
import com.agent.training.lab.common.step.StandardStepValidator;
import com.agent.training.lab.standard.dto.*;
import com.agent.training.lab.standard.service.StandardTrainingService;
import com.agent.training.lab.standard.debug.DebugSession;
import com.agent.training.lab.standard.debug.DebugSessionManager;
import com.agent.training.lab.standard.hook.HookEngine;
import com.agent.training.lab.standard.hook.HookResult;
import com.agent.training.lab.standard.validator.GraphDataHelper;
import com.fasterxml.jackson.databind.JsonNode;
import com.agent.training.task.client.TaskClient;
import com.agent.training.task.dto.TaskDTO;
import com.dify.infra.app.common.appinfo.client.DifyAppInfoClient;
import com.dify.infra.app.common.files.client.DifyAppFilesClient;
import com.dify.infra.app.workflow.run.client.DifyAppWorkflowClient;
import com.dify.infra.app.workflow.run.dto.StopTaskRequest;
import com.dify.infra.app.workflow.run.dto.WorkflowRunRequest;
import com.dify.infra.app.workflow.run.dto.WorkflowStreamEvent;
import com.dify.infra.app.core.DifyAppApiException;
import com.dify.infra.app.common.appinfo.dto.AppParametersResponse;
import com.dify.infra.console.client.DifyWorkflowClient;
import com.dify.infra.console.request.DifyWorkflowRunRequest;
import com.agent.training.lab.common.lock.WorkflowRunLockManager;
import com.agent.training.lab.pool.entity.WorkflowAppPool;
import com.agent.training.lab.pool.service.WorkflowAppPoolService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;
import reactor.core.scheduler.Schedulers;

import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 标准演练模式服务实现类
 * 负责处理标准模式下的任务加载、状态管理、步骤校验和运行执行。
 */
@Service
@Slf4j
public class StandardTrainingServiceImpl implements StandardTrainingService {

    @Autowired
    private StudentTaskProgressService progressService;
    @Autowired
    private StandardStepValidator stepValidator;
    @Autowired
    private ConsoleDraftSyncService consoleDraftSyncService;
    @Autowired
    private TaskClient taskClient;

    @Autowired
    private ExecutionClient executionClient;

    @Autowired
    private DifyAppWorkflowClient difyAppWorkflowClient;

    @Autowired
    private DifyWorkflowClient difyWorkflowClient;

    @Autowired
    private WorkflowRunLockManager workflowRunLockManager;

    @Autowired
    private WorkflowAppPoolService workflowAppPoolService;

    @Autowired
    private LabWorkflowService labWorkflowService;

    @Autowired
    private DifyAppInfoClient difyAppInfoClient;

    @Autowired
    private DifyAppFilesClient difyAppFilesClient;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private HookEngine hookEngine;

    @Autowired
    private DebugSessionManager debugSessionManager;

    @Autowired
    private RunningWorkflowRegistry runningWorkflowRegistry;

    @Override
    public StandardTrainingViewDTO getView(UUID userId, UUID taskId) {
        return labWorkflowService.getStandardView(userId, taskId);
    }

    @Override
    public StandardRunPreflightDTO runPreflight(UUID userId) {
        if (userId == null) {
            throw new BusinessException("bad_request", "userId 不能为空");
        }
        String lockKey = workflowRunLockManager.lockKeyForUser(userId.toString());
        boolean lockHeld = workflowRunLockManager.isLocked(lockKey);
        boolean registered = runningWorkflowRegistry.isRunning(userId);
        StandardRunPreflightDTO dto = new StandardRunPreflightDTO();
        dto.setRunning(lockHeld || registered);
        return dto;
    }

    @Override
    @Transactional
    public StudentStandardStateDTO saveGraph(SaveStandardGraphRequest request) {
        if (request == null || request.getUserId() == null || request.getTaskId() == null) {
            throw new BusinessException("bad_request", "userId/taskId 不能为空");
        }
        TaskDTO task = getTaskOrThrow(request.getTaskId());
        StudentTaskProgress progress = labWorkflowService.getOrCreateProgress(request.getUserId(), request.getTaskId(), task);
        String graphJson = request.getGraphData() instanceof String s ? s : writeAsStringOrNull(request.getGraphData());
        labWorkflowService.saveGraph(progress, graphJson);
        return labWorkflowService.getStandardStateDTO(request.getUserId(), request.getTaskId());
    }

    @Override
    public StepValidationResultDTO validateCurrentStep(StepActionRequest request) {
        StudentTaskProgress progress = labWorkflowService.getProgress(request.getUserId(), request.getTaskId());
        if (progress == null) throw new BusinessException("standard_state_not_found", "未找到标准演练进度记录");
        TaskDTO task = getTaskOrThrow(progress.getTaskId());
        return labWorkflowService.getStepValidationResult(request.getUserId(), request.getTaskId(), task, toMap(request.getGraphData()));
    }

    @Override
    @Transactional
    public StudentStandardStateDTO completeCurrentStep(StepActionRequest request) {
        StudentTaskProgress progress = labWorkflowService.getProgress(request.getUserId(), request.getTaskId());
        if (progress == null) throw new BusinessException("standard_state_not_found", "未找到标准演练进度记录");
        TaskDTO task = getTaskOrThrow(progress.getTaskId());
        labWorkflowService.completeStep(request.getUserId(), request.getTaskId(), task, toMap(request.getGraphData()));
        return labWorkflowService.getStandardStateDTO(request.getUserId(), request.getTaskId());
    }

    private WorkflowRunRequest buildWorkflowRunRequest(UUID userId, Object inputs) {
        WorkflowRunRequest request = new WorkflowRunRequest();
        request.setInputs(inputs != null ? objectMapper.convertValue(inputs, Map.class) : Collections.emptyMap());
        request.setResponseMode("streaming");
        request.setUser(userId.toString());
        return request;
    }

    private ServerSentEvent<String> toServerSentEvent(ServerSentEvent<WorkflowStreamEvent> sse) {
        WorkflowStreamEvent event = sse.data();
        String jsonStr = null;
        if (event != null) {
            try {
                jsonStr = objectMapper.writeValueAsString(event);
            } catch (Exception e) {
                log.warn("序列化 SSE 事件失败(不影响主流程): {}", e.getMessage());
            }
        }
        
        return ServerSentEvent.<String>builder()
                .id(sse.id())
                .event(sse.event())
                .comment(sse.comment())
                .retry(sse.retry())
                .data(jsonStr)
                .build();
    }

    /**
     * 将工作流 SSE 转为带 branch 标识的字符串 SSE，用于对比实验双路实时推送。
     */
    @SuppressWarnings("unchecked")
    private ServerSentEvent<String> toServerSentEventWithBranch(ServerSentEvent<WorkflowStreamEvent> sse, String branch) {
        WorkflowStreamEvent event = sse.data();
        String jsonStr = null;
        if (event != null) {
            try {
                Map<String, Object> map = objectMapper.convertValue(event, Map.class);
                map.put("branch", branch);
                jsonStr = objectMapper.writeValueAsString(map);
            } catch (Exception e) {
                log.warn("序列化带 branch 的 SSE 事件失败: {}", e.getMessage());
            }
        }
        return ServerSentEvent.<String>builder()
                .id(sse.id())
                .event(sse.event())
                .comment(sse.comment())
                .retry(sse.retry())
                .data(jsonStr)
                .build();
    }

    private void saveExecutionTraceAsync(UUID userId, UUID taskId, Object inputs,
            WorkflowStreamAuditContext ctx) {
        saveExecutionTraceAsync(userId, taskId, inputs, ctx, null);
    }

    private void saveExecutionTraceAsync(UUID userId, UUID taskId, Object inputs,
            WorkflowStreamAuditContext ctx, UUID traceId) {
        ExecutionTraceDTO trace = WorkflowStreamTraceBuilder.buildTrace(
                ctx, userId, taskId, inputs, "STANDARD", null, objectMapper, null);
        if (traceId != null) trace.setId(traceId);
        Mono.fromRunnable(() -> {
            try {
                executionClient.saveTrace(trace);
            } catch (Exception e) {
                log.error("保存审计记录失败", e);
            }
        })
                .subscribeOn(Schedulers.boundedElastic())
                .subscribe();
    }

    private void saveSnapshotAsync(UUID traceId, UUID userId, UUID taskId, String nodeId, int nodeIndex,
            Map<String, Object> inputs, Map<String, Object> outputs) {
        ExecutionSnapshotDTO dto = new ExecutionSnapshotDTO();
        dto.setExecutionTraceId(traceId);
        dto.setUserId(userId);
        dto.setTaskId(taskId);
        dto.setNodeId(nodeId);
        dto.setNodeIndex(nodeIndex);
        Map<String, Object> snapshotData = new LinkedHashMap<>();
        snapshotData.put("inputs", inputs != null ? inputs : Collections.emptyMap());
        snapshotData.put("outputs", outputs != null ? outputs : Collections.emptyMap());
        dto.setSnapshotData(snapshotData);
        Mono.fromRunnable(() -> {
            try {
                executionClient.saveSnapshot(dto);
            } catch (Exception e) {
                log.warn("保存快照失败 nodeId={}", nodeId, e);
            }
        }).subscribeOn(Schedulers.boundedElastic()).subscribe();
    }

    /**
     * 运行标准演练工作流 (SSE 流式响应)
     * 使用 Console 动态工作流：先同步当前学生图草稿到 Dify，再执行 draft/run，与自由模式一致。
     */
    @Override
    public Flux<ServerSentEvent<String>> runStream(RunStandardRequest request) {
        if (request == null || request.getUserId() == null || request.getTaskId() == null) {
            return Flux.error(new IllegalArgumentException("userId/taskId 不能为空"));
        }
        UUID userId = request.getUserId();
        UUID taskId = request.getTaskId();
        Object inputs = request.getInputs();
        TaskDTO task = getTaskOrThrow(taskId);
        StudentTaskProgress progress = progressService.get(userId, taskId);
        if (progress == null) {
            return Flux.error(new BusinessException("standard_state_not_found", "未找到标准演练进度记录"));
        }
        if (!stepValidator.canRun(progress, task)) {
            return Flux.error(new BusinessException("standard_not_completed", "标准演练需要先完成所有步骤"));
        }
        StandardStepProtocolDTO protocol = stepValidator.parseProtocol(task, taskId);
        Map<String, Object> rawInputs = inputs != null ? objectMapper.convertValue(inputs, Map.class) : new LinkedHashMap<>();
        Object hooksConfig = protocol != null && protocol.getHooks() != null ? protocol.getHooks() : null;
        @SuppressWarnings("unchecked")
        Object preHooks = hooksConfig instanceof Map ? ((Map<String, Object>) hooksConfig).get("pre") : null;
        HookResult preResult = hookEngine.applyPreHooks(rawInputs, preHooks);
        Map<String, Object> effectiveInputs = preResult.getModifiedInputs() != null ? preResult.getModifiedInputs() : rawInputs;

        String runLockKey = workflowRunLockManager.lockKeyForUser(userId.toString());
        if (!workflowRunLockManager.tryAcquire(runLockKey)) {
            return Flux.error(new BusinessException("workflow_running", "该学生已有正在运行的实验，请稍后重试"));
        }

        String appMode = (task.getDifyAppMode() != null && !task.getDifyAppMode().isBlank()) ? task.getDifyAppMode() : "workflow";
        String difyAppId;
        try {
            difyAppId = workflowAppPoolService.allocate(userId, appMode);
        } catch (Exception e) {
            workflowRunLockManager.release(runLockKey);
            return Flux.error(new BusinessException("app_pool_unavailable", "暂无可用执行环境，请稍后重试"));
        }

        Map<String, Object> stateGraph = readAsMap(progress.getGraphData());
        if (stateGraph == null || stateGraph.isEmpty()) {
            workflowAppPoolService.release(difyAppId, userId);
            workflowRunLockManager.release(runLockKey);
            return Flux.error(new BusinessException("standard_state_empty_graph", "当前演练图数据为空"));
        }
        if (WorkflowAppPool.APP_MODE_ADVANCED_CHAT.equals(appMode) && request.getConversationVariables() != null && !request.getConversationVariables().isEmpty()) {
            stateGraph = new LinkedHashMap<>(stateGraph);
            stateGraph.put("conversation_variables", request.getConversationVariables());
        }

        try {
            consoleDraftSyncService.syncDraft(difyAppId, stateGraph, appMode);
        } catch (Exception e) {
            log.warn("标准演练同步草稿失败: {}", e.getMessage());
            workflowAppPoolService.release(difyAppId, userId);
            workflowRunLockManager.release(runLockKey);
            return Flux.error(new BusinessException("sync_failed_before_run", "同步失败: " + e.getMessage()));
        }

        String difyApiKey = task.getDifyApiKey() != null ? task.getDifyApiKey() : "";
        runningWorkflowRegistry.register(userId, taskId, difyApiKey);

        DifyWorkflowRunRequest consoleRequest = new DifyWorkflowRunRequest();
        consoleRequest.setInputs(effectiveInputs);
        consoleRequest.setResponseMode("streaming");
        consoleRequest.setUser(userId.toString());
        if (WorkflowAppPool.APP_MODE_ADVANCED_CHAT.equals(appMode)) {
            if (request.getQuery() != null) consoleRequest.setQuery(request.getQuery());
            if (request.getConversationId() != null && !request.getConversationId().isBlank())
                consoleRequest.setConversationId(request.getConversationId());
            if (request.getParentMessageId() != null && !request.getParentMessageId().isBlank())
                consoleRequest.setParentMessageId(request.getParentMessageId());
        }

        WorkflowStreamAuditContext ctx = new WorkflowStreamAuditContext(true);
        WorkflowStreamEventParser parser = new WorkflowStreamEventParser(objectMapper);
        AtomicReference<HookResult> postHookResult = new AtomicReference<>(HookResult.empty());
        UUID traceId = UUID.randomUUID();

        Flux<ServerSentEvent<String>> mainFlux = difyWorkflowClient.runWorkflowDraftFlux(difyAppId, consoleRequest, appMode)
                .doFinally(signalType -> {
                    runningWorkflowRegistry.unregister(userId);
                    workflowAppPoolService.release(difyAppId, userId);
                    workflowRunLockManager.release(runLockKey);
                })
                .doOnNext(sse -> {
                    String jsonStr = sse.data();
                    if (jsonStr == null) return;
                    try {
                        JsonNode root = objectMapper.readTree(jsonStr);
                        String taskIdStr = null;
                        if (root.has("task_id") && root.get("task_id").isTextual()) taskIdStr = root.get("task_id").asText();
                        else if (root.has("data") && root.get("data").isObject() && root.get("data").has("task_id"))
                            taskIdStr = root.get("data").get("task_id").asText(null);
                        if (taskIdStr != null && !taskIdStr.isBlank()) runningWorkflowRegistry.updateDifyTaskId(userId, taskIdStr);
                        String event = root.has("event") ? root.path("event").asText() : null;
                        JsonNode dataNode = root.has("data") && root.get("data").isObject() ? root.get("data") : null;
                        JsonNode effective = dataNode != null ? dataNode : root;
                        if (event != null) {
                            if (dataNode != null) parser.parseEvent(event, dataNode, ctx);
                            if ("node_finished".equals(event)) {
                                String nodeId = effective.has("node_id") ? effective.get("node_id").asText(null) : null;
                                int nodeIndex = effective.has("index") ? effective.get("index").asInt(0) : 0;
                                Map<String, Object> nodeInputs = effective.has("inputs") ? objectMapper.convertValue(effective.get("inputs"), Map.class) : Collections.emptyMap();
                                Map<String, Object> nodeOutputs = effective.has("outputs") ? objectMapper.convertValue(effective.get("outputs"), Map.class) : Collections.emptyMap();
                                if (nodeId != null) saveSnapshotAsync(traceId, userId, taskId, nodeId, nodeIndex, nodeInputs, nodeOutputs);
                            }
                            if ("workflow_finished".equals(event)) {
                                @SuppressWarnings("unchecked")
                                Object postHooks = hooksConfig instanceof Map ? ((Map<String, Object>) hooksConfig).get("post") : null;
                                Map<String, Object> out = ctx.getOutputs().get();
                                HookResult pr = hookEngine.applyPostHooks(out, postHooks, effectiveInputs);
                                postHookResult.set(pr != null ? pr : HookResult.empty());
                            }
                        }
                    } catch (Exception e) {
                        log.warn("解析标准演练 SSE 失败: {}", e.getMessage());
                    }
                })
                .doOnComplete(() -> saveExecutionTraceAsync(userId, taskId, effectiveInputs, ctx, traceId));

        Flux<ServerSentEvent<String>> hookWarningFlux = Flux.defer(() -> {
            HookResult pr = postHookResult.get();
            if (pr != null && pr.getWarnings() != null && !pr.getWarnings().isEmpty()) {
                return Flux.just(buildHookWarningEvent(pr.getWarnings()));
            }
            return Flux.empty();
        });

        return mainFlux.concatWith(hookWarningFlux);
    }

    private ServerSentEvent<String> buildHookWarningEvent(List<String> warnings) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("warnings", warnings);
        try {
            String json = objectMapper.writeValueAsString(data);
            return ServerSentEvent.<String>builder().event("hook_warning").data(json).build();
        } catch (Exception e) {
            log.warn("序列化 hook_warning 失败", e);
            return ServerSentEvent.<String>builder().event("hook_warning").data("{\"warnings\":[]}").build();
        }
    }

    @Override
    public Flux<ServerSentEvent<String>> runDebugStream(RunDebugRequest request) {
        if (request == null || request.getUserId() == null || request.getTaskId() == null) {
            return Flux.error(new BusinessException("bad_request", "userId/taskId 不能为空"));
        }
        UUID userId = request.getUserId();
        UUID taskId = request.getTaskId();
        TaskDTO task = getTaskOrThrow(taskId);
        StudentTaskProgress progress = progressService.get(userId, taskId);
        if (progress == null) {
            return Flux.error(new BusinessException("standard_state_not_found", "未找到标准演练进度记录"));
        }
        if (!stepValidator.canRun(progress, task)) {
            return Flux.error(new BusinessException("standard_not_completed", "标准演练需要先完成所有步骤"));
        }
        StandardStepProtocolDTO protocol = stepValidator.parseProtocol(task, taskId);

        Map<String, Object> rawInputs = request.getInputs() != null ? objectMapper.convertValue(request.getInputs(), Map.class) : new LinkedHashMap<>();
        Object hooksConfig = protocol != null && protocol.getHooks() != null ? protocol.getHooks() : null;
        @SuppressWarnings("unchecked")
        Object preHooks = hooksConfig instanceof Map ? ((Map<String, Object>) hooksConfig).get("pre") : null;
        HookResult preResult = hookEngine.applyPreHooks(rawInputs, preHooks);
        Map<String, Object> baseInputs = preResult.getModifiedInputs() != null ? preResult.getModifiedInputs() : rawInputs;
        final Map<String, Object> effectiveInputs = fillMissingInputsFromGraph(progress.getGraphData(), baseInputs);

        String runLockKey = workflowRunLockManager.lockKeyForUser(userId.toString());
        if (!workflowRunLockManager.tryAcquire(runLockKey)) {
            return Flux.error(new BusinessException("workflow_running", "该学生已有正在运行的实验，请稍后重试"));
        }

        String appMode = (task.getDifyAppMode() != null && !task.getDifyAppMode().isBlank()) ? task.getDifyAppMode() : "workflow";
        String difyAppId;
        try {
            difyAppId = workflowAppPoolService.allocate(userId, appMode);
        } catch (Exception e) {
            workflowRunLockManager.release(runLockKey);
            return Flux.error(new BusinessException("app_pool_unavailable", "暂无可用执行环境，请稍后重试"));
        }

        Map<String, Object> stateGraph = readAsMap(progress.getGraphData());
        if (stateGraph == null || stateGraph.isEmpty()) {
            workflowAppPoolService.release(difyAppId, userId);
            workflowRunLockManager.release(runLockKey);
            return Flux.error(new BusinessException("standard_state_empty_graph", "当前演练图数据为空"));
        }

        try {
            consoleDraftSyncService.syncDraft(difyAppId, stateGraph, appMode);
        } catch (Exception e) {
            log.warn("调试前同步草稿失败: {}", e.getMessage());
            workflowAppPoolService.release(difyAppId, userId);
            workflowRunLockManager.release(runLockKey);
            return Flux.error(new BusinessException("sync_failed_before_run", "同步失败: " + e.getMessage()));
        }

        runningWorkflowRegistry.register(userId, taskId, "");

        DifyWorkflowRunRequest consoleRequest = new DifyWorkflowRunRequest();
        consoleRequest.setInputs(effectiveInputs);
        consoleRequest.setResponseMode("streaming");
        consoleRequest.setUser(userId.toString());

        WorkflowStreamAuditContext ctx = new WorkflowStreamAuditContext();
        WorkflowStreamEventParser parser = new WorkflowStreamEventParser(objectMapper);

        UUID sessionId = UUID.randomUUID();
        Set<String> breakpoints = request.getBreakpoints() != null && !request.getBreakpoints().isEmpty()
                ? new LinkedHashSet<>(request.getBreakpoints()) : Set.of();
        Sinks.Many<ServerSentEvent<String>> sink = Sinks.many().unicast().onBackpressureBuffer();
        DebugSession session = debugSessionManager.createSession(sessionId, breakpoints, sink);
        if (breakpoints.isEmpty()) {
            session.setStepNextMode(true);
        }

        log.info("[DEBUG-STREAM] 创建调试会话 sessionId={}, breakpoints={}, stepNextMode={}", sessionId, breakpoints, breakpoints.isEmpty());

        ServerSentEvent<String> sessionEvent = buildDebugSessionEvent(sessionId);
        Flux<ServerSentEvent<String>> difyFlux = difyWorkflowClient.runWorkflowDraftFlux(difyAppId, consoleRequest, appMode);

        // 所有事件通过同一个 sink 发出，避免 Flux.just().concatWith() 导致 Spring MVC SSE 响应缓冲不刷出
        return sink.asFlux()
                .doOnSubscribe(ignore -> {
                    sink.tryEmitNext(sessionEvent);
                    difyFlux.subscribe(
                            sse -> handleDebugSSE(sse, session, sink, parser, ctx),
                            err -> {
                                log.warn("[DEBUG-STREAM] Dify 调用异常: {}", err.getMessage());
                                sink.tryEmitNext(buildDebugStreamErrorEvent(err));
                                sink.tryEmitComplete();
                            },
                            () -> {
                                log.info("[DEBUG-STREAM] Dify 上游流结束, sessionState={}", session.getState());
                                saveExecutionTraceAsync(userId, taskId, effectiveInputs, ctx);
                                if (session.getState() == DebugSession.State.PAUSED) {
                                    session.setSourceCompleted(true);
                                } else {
                                    sink.tryEmitComplete();
                                }
                            }
                    );
                })
                .doFinally(signalType -> {
                    runningWorkflowRegistry.unregister(userId);
                    workflowAppPoolService.release(difyAppId, userId);
                    workflowRunLockManager.release(runLockKey);
                })
                .doOnCancel(() -> debugSessionManager.removeSession(sessionId));
    }

    /**
     * 从 Dify SSE 事件 JSON 中提取 event 和 node_id。
     * 兼容两种格式：
     * 1) 嵌套格式: {"event":"node_finished","data":{"node_id":"xxx",...}}
     * 2) 扁平格式: {"event":"node_finished","node_id":"xxx",...}
     */
    private static class DebugSSEParsed {
        final String event;
        final String nodeId;
        final String title;
        final JsonNode root;
        final JsonNode dataNode;

        DebugSSEParsed(String event, String nodeId, String title, JsonNode root, JsonNode dataNode) {
            this.event = event;
            this.nodeId = nodeId;
            this.title = title;
            this.root = root;
            this.dataNode = dataNode;
        }
    }

    private DebugSSEParsed parseDebugSSE(String jsonStr) {
        if (jsonStr == null || jsonStr.isBlank()) return null;
        try {
            JsonNode root = objectMapper.readTree(jsonStr);
            String event = root.has("event") ? root.path("event").asText(null) : null;
            JsonNode dataNode = root.has("data") && root.get("data").isObject() ? root.get("data") : null;
            JsonNode effective = dataNode != null ? dataNode : root;
            String nodeId = effective.has("node_id") ? effective.get("node_id").asText(null) : null;
            String title = effective.has("title") ? effective.get("title").asText(null) : null;
            return new DebugSSEParsed(event, nodeId, title, root, dataNode);
        } catch (Exception e) {
            log.warn("[DEBUG-STREAM] JSON 解析失败: {}", e.getMessage());
            return null;
        }
    }

    private void handleDebugSSE(ServerSentEvent<String> sse, DebugSession session,
                                Sinks.Many<ServerSentEvent<String>> sink,
                                WorkflowStreamEventParser parser, WorkflowStreamAuditContext ctx) {
        DebugSSEParsed parsed = parseDebugSSE(sse.data());
        String event = parsed != null ? parsed.event : null;

        if (log.isDebugEnabled()) {
            log.debug("[DEBUG-STREAM] SSE event={}, nodeId={}, state={}, breakpoints={}",
                    event, parsed != null ? parsed.nodeId : "N/A", session.getState(), session.getBreakpoints());
        }

        if (parsed != null && event != null && parsed.dataNode != null) {
            try { parser.parseEvent(event, parsed.dataNode, ctx); } catch (Exception ignored) {}
        }

        if (session.getState() == DebugSession.State.PAUSED) {
            if (log.isDebugEnabled()) log.debug("[DEBUG-STREAM] 已暂停，缓冲 event={}", event);
            session.bufferEvent(sse);
            return;
        }

        if (parsed != null && event != null && parsed.nodeId != null) {
            boolean isNodeStart = "node_started".equals(event);
            boolean isNodeFinish = "node_finished".equals(event);

            if (isNodeStart && session.hasBreakpoint(parsed.nodeId)) {
                log.info("[DEBUG-STREAM] >>> 断点命中(node_started) nodeId={}", parsed.nodeId);
                session.setCurrentNodeId(parsed.nodeId);
                sink.tryEmitNext(sse);
                sink.tryEmitNext(buildDebugPausedEvent(parsed));
                session.setState(DebugSession.State.PAUSED);
                return;
            }

            if (isNodeFinish) {
                if (session.isStepNextMode()) {
                    log.info("[DEBUG-STREAM] >>> 单步暂停(node_finished) nodeId={}", parsed.nodeId);
                    session.setCurrentNodeId(parsed.nodeId);
                    sink.tryEmitNext(sse);
                    sink.tryEmitNext(buildDebugPausedEvent(parsed));
                    session.setStepNextMode(false);
                    session.setState(DebugSession.State.PAUSED);
                    return;
                }
                if (session.hasBreakpoint(parsed.nodeId)) {
                    log.info("[DEBUG-STREAM] >>> 断点命中(node_finished) nodeId={}", parsed.nodeId);
                    session.setCurrentNodeId(parsed.nodeId);
                    sink.tryEmitNext(sse);
                    sink.tryEmitNext(buildDebugPausedEvent(parsed));
                    session.setState(DebugSession.State.PAUSED);
                    return;
                }
            }
        }

        if ("workflow_finished".equals(event)) {
            log.info("[DEBUG-STREAM] 工作流结束（未命中任何断点）");
            session.setState(DebugSession.State.COMPLETED);
        }

        sink.tryEmitNext(sse);
    }

    private ServerSentEvent<String> buildDebugSessionEvent(UUID sessionId) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("__debug_session", true);
        data.put("sessionId", sessionId.toString());
        try {
            return ServerSentEvent.<String>builder().event("debug_session").data(objectMapper.writeValueAsString(data)).build();
        } catch (Exception e) {
            return ServerSentEvent.<String>builder().event("debug_session").data("{\"__debug_session\":true,\"sessionId\":\"" + sessionId + "\"}").build();
        }
    }

    private ServerSentEvent<String> buildDebugStreamErrorEvent(Throwable err) {
        String message = err.getMessage();
        if (err instanceof DifyAppApiException) {
            String body = ((DifyAppApiException) err).getResponseBody();
            if (body != null && !body.isBlank()) {
                try {
                    JsonNode node = objectMapper.readTree(body);
                    if (node.has("message") && node.get("message").isTextual()) {
                        message = node.get("message").asText();
                    }
                } catch (Exception ignored) {}
            }
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("message", message != null ? message : "执行失败");
        try {
            return ServerSentEvent.<String>builder().event("error").data(objectMapper.writeValueAsString(data)).build();
        } catch (Exception e) {
            return ServerSentEvent.<String>builder().event("error").data("{\"message\":\"" + (message != null ? message.replace("\"", "\\\"") : "执行失败") + "\"}").build();
        }
    }

    /**
     * 用 Dify 应用 parameters 的 user_input_form 补全缺失的必填/表单项，避免 Dify 返回 "X is required in input form"。
     */
    private Map<String, Object> fillMissingRequiredInputsFromApp(String apiKey, Map<String, Object> inputs) {
        if (apiKey == null || apiKey.isBlank()) return inputs;
        Map<String, Object> out = inputs != null ? new LinkedHashMap<>(inputs) : new LinkedHashMap<>();
        try {
            AppParametersResponse params = difyAppInfoClient.getParametersBlocking(apiKey);
            if (params == null || params.getUserInputForm() == null || !params.getUserInputForm().isArray()) return out;
            for (JsonNode item : params.getUserInputForm()) {
                if (!item.isObject()) continue;
                JsonNode var = item.has("variable") ? item.get("variable") : item.get("key");
                if (var == null || !var.isTextual()) continue;
                String key = var.asText();
                if (key == null || key.isBlank()) continue;
                if (!out.containsKey(key)) out.put(key, "");
            }
        } catch (Exception e) {
            log.debug("获取 Dify 参数补全 inputs 失败，沿用原 inputs: {}", e.getMessage());
        }
        return out;
    }

    /**
     * 用当前图的 start 节点 variables 补全 inputs 中缺失的键（如代码执行等节点依赖的变量），
     * 避免调试时 Dify 返回 "X is required in input form"。
     */
    private Map<String, Object> fillMissingInputsFromGraph(String graphData, Map<String, Object> inputs) {
        Map<String, Object> out = inputs != null ? new LinkedHashMap<>(inputs) : new LinkedHashMap<>();
        if (graphData == null || graphData.isBlank()) return out;
        Map<String, Object> graph = readAsMap(graphData);
        if (graph == null) return out;
        for (Map<String, Object> node : GraphDataHelper.getNodes(graph)) {
            if (!"start".equals(GraphDataHelper.getNodeType(node))) continue;
            Map<String, Object> data = GraphDataHelper.getNodeData(node);
            Object vars = data.get("variables");
            if (!(vars instanceof List<?> list)) continue;
            for (Object v : list) {
                if (!(v instanceof Map<?, ?> m)) continue;
                Map<String, Object> varMap = (Map<String, Object>) m;
                String type = varMap.get("type") != null ? String.valueOf(varMap.get("type")).toLowerCase() : "";
                if ("file-list".equals(type) || "file".equals(type)) continue;
                Object varObj = varMap.get("variable") != null ? varMap.get("variable") : varMap.get("key");
                if (varObj == null) varObj = varMap.get("label");
                if (varObj == null) continue;
                String key = String.valueOf(varObj).trim();
                if (key.isEmpty()) continue;
                if (!out.containsKey(key)) out.put(key, "");
            }
            break;
        }
        return out;
    }

    private ServerSentEvent<String> buildDebugPausedEvent(DebugSSEParsed parsed) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("__debug_paused", true);
        payload.put("node_id", parsed.nodeId);
        if (parsed.title != null) payload.put("title", parsed.title);
        JsonNode effective = parsed.dataNode != null ? parsed.dataNode : parsed.root;
        if (effective != null && effective.has("outputs")) {
            try { payload.put("observation", objectMapper.convertValue(effective.get("outputs"), Object.class)); }
            catch (Exception ignored) {}
        }
        try {
            return ServerSentEvent.<String>builder().event("debug_paused").data(objectMapper.writeValueAsString(payload)).build();
        } catch (Exception e) {
            return ServerSentEvent.<String>builder().event("debug_paused").data("{\"__debug_paused\":true,\"node_id\":\"" + parsed.nodeId + "\"}").build();
        }
    }

    @Override
    public DebugStateDTO getDebugState(UUID sessionId) {
        DebugSession session = sessionId != null ? debugSessionManager.getSession(sessionId) : null;
        if (session == null) {
            DebugStateDTO dto = new DebugStateDTO();
            dto.setSessionId(sessionId);
            dto.setState("UNKNOWN");
            return dto;
        }
        DebugStateDTO dto = new DebugStateDTO();
        dto.setSessionId(session.getSessionId());
        dto.setState(session.getState().name());
        dto.setCurrentNodeId(session.getCurrentNodeId());
        dto.setBreakpoints(session.getBreakpoints() != null ? new ArrayList<>(session.getBreakpoints()) : List.of());
        return dto;
    }

    @Override
    public void resumeDebug(UUID sessionId) {
        if (sessionId == null) throw new BusinessException("bad_request", "sessionId 不能为空");
        DebugSession session = debugSessionManager.getSession(sessionId);
        if (session == null) throw new BusinessException("debug_session_not_found", "调试会话不存在或已过期");
        if (session.getState() != DebugSession.State.PAUSED) {
            throw new BusinessException("debug_not_paused", "当前未处于暂停状态");
        }
        session.setState(DebugSession.State.RUNNING);
        session.flushBufferToSink();
        session.completeSinkIfSourceCompleted();
    }

    @Override
    public void stepNextDebug(UUID sessionId) {
        if (sessionId == null) throw new BusinessException("bad_request", "sessionId 不能为空");
        DebugSession session = debugSessionManager.getSession(sessionId);
        if (session == null) throw new BusinessException("debug_session_not_found", "调试会话不存在或已过期");
        if (session.getState() != DebugSession.State.PAUSED) {
            throw new BusinessException("debug_not_paused", "当前未处于暂停状态");
        }
        session.setStepNextMode(true);
        session.setState(DebugSession.State.RUNNING);
        session.flushBufferToSink();
        session.completeSinkIfSourceCompleted();
    }

    @Override
    public List<ExecutionSnapshotDTO> listSnapshots(UUID traceId) {
        if (traceId == null) return List.of();
        return executionClient.listSnapshots(traceId);
    }

    @Override
    public Flux<ServerSentEvent<String>> rollbackStream(RollbackRequest request) {
        if (request == null || request.getUserId() == null || request.getTaskId() == null
                || request.getTraceId() == null || request.getNodeId() == null || request.getNodeId().isBlank()) {
            return Flux.error(new BusinessException("bad_request", "userId、taskId、traceId、nodeId 不能为空"));
        }
        ExecutionTraceDTO trace = executionClient.getTrace(request.getTraceId());
        if (trace == null) {
            return Flux.error(new BusinessException("trace_not_found", "未找到该次执行记录"));
        }
        // 回溯使用「该次执行」的工作流级初始 inputs（当时发给 Dify 的入参），而非节点快照里的节点级 inputs
        @SuppressWarnings("unchecked")
        Map<String, Object> baseInputs = trace.getInputs() instanceof Map
                ? new LinkedHashMap<>((Map<String, Object>) trace.getInputs())
                : trace.getInputs() != null
                        ? objectMapper.convertValue(trace.getInputs(), Map.class)
                        : new LinkedHashMap<>();
        if (request.getModifiedInputs() != null && !request.getModifiedInputs().isEmpty()) {
            baseInputs.putAll(request.getModifiedInputs());
        }
        RunStandardRequest runReq = new RunStandardRequest();
        runReq.setUserId(request.getUserId());
        runReq.setTaskId(request.getTaskId());
        runReq.setInputs(baseInputs);
        return runStream(runReq);
    }

    @Override
    public Flux<ServerSentEvent<String>> runShadowStream(ShadowRunRequest request) {
        if (request == null || request.getUserId() == null || request.getTaskId() == null
                || request.getVariantInputs() == null || request.getVariantInputs().size() < 2) {
            return Flux.error(new BusinessException("bad_request", "userId、taskId 及至少两组 variantInputs 不能为空"));
        }
        TaskDTO task = getTaskOrThrow(request.getTaskId());
        if (task.getDifyApiKey() == null || task.getDifyApiKey().isBlank()) {
            return Flux.error(new BusinessException("dify_api_key_missing", "任务未配置发布态 Dify API Key"));
        }
        StudentTaskProgress progress = progressService.get(request.getUserId(), request.getTaskId());
        if (progress == null) {
            return Flux.error(new BusinessException("standard_state_not_found", "未找到标准演练进度记录"));
        }
        if (!stepValidator.canRun(progress, task)) {
            return Flux.error(new BusinessException("standard_not_completed", "标准演练需要先完成所有步骤"));
        }
        StandardStepProtocolDTO protocol = stepValidator.parseProtocol(task, request.getTaskId());

        Map<String, Object> inputsA = request.getVariantInputs().get(0) != null ? request.getVariantInputs().get(0) : new LinkedHashMap<>();
        Map<String, Object> inputsB = request.getVariantInputs().get(1) != null ? request.getVariantInputs().get(1) : new LinkedHashMap<>();
        Object hooksConfig = protocol != null && protocol.getHooks() != null ? protocol.getHooks() : null;
        @SuppressWarnings("unchecked")
        Object preHooks = hooksConfig instanceof Map ? ((Map<String, Object>) hooksConfig).get("pre") : null;
        Map<String, Object> effectiveARaw = hookEngine.applyPreHooks(inputsA, preHooks).getModifiedInputs();
        final Map<String, Object> effectiveA = effectiveARaw != null ? effectiveARaw : inputsA;
        Map<String, Object> effectiveBRaw = hookEngine.applyPreHooks(inputsB, preHooks).getModifiedInputs();
        final Map<String, Object> effectiveB = effectiveBRaw != null ? effectiveBRaw : inputsB;

        UUID comparisonGroupId = UUID.randomUUID();
        final String apiKey = task.getDifyApiKey();
        final UUID reqUserId = request.getUserId();
        final UUID reqTaskId = request.getTaskId();
        final UUID stateId = progress.getId();
        final WorkflowRunRequest runRequestA = buildWorkflowRunRequest(reqUserId, effectiveA);
        final WorkflowRunRequest runRequestB = buildWorkflowRunRequest(reqUserId, effectiveB);

        WorkflowStreamAuditContext ctxA = new WorkflowStreamAuditContext();
        WorkflowStreamAuditContext ctxB = new WorkflowStreamAuditContext();
        WorkflowStreamEventParser parserA = new WorkflowStreamEventParser(objectMapper);
        WorkflowStreamEventParser parserB = new WorkflowStreamEventParser(objectMapper);

        Flux<ServerSentEvent<String>> fluxA = difyAppWorkflowClient.runWorkflowStream(apiKey, runRequestA)
                .doOnNext(sse -> {
                    WorkflowStreamEvent ev = sse.data();
                    if (ev != null)
                        parserA.parseEvent(ev.getEvent(), ev.getData(), ctxA);
                })
                .map(sse -> toServerSentEventWithBranch(sse, "A"));

        Flux<ServerSentEvent<String>> fluxB = difyAppWorkflowClient.runWorkflowStream(apiKey, runRequestB)
                .doOnNext(sse -> {
                    WorkflowStreamEvent ev = sse.data();
                    if (ev != null)
                        parserB.parseEvent(ev.getEvent(), ev.getData(), ctxB);
                })
                .map(sse -> toServerSentEventWithBranch(sse, "B"));

        Flux<ServerSentEvent<String>> merged = Flux.merge(fluxA, fluxB);

        return merged.concatWith(Mono.defer(() -> {
            ExecutionTraceDTO traceA = WorkflowStreamTraceBuilder.buildTrace(
                    ctxA, reqUserId, reqTaskId, effectiveA, "STANDARD", null, objectMapper, null);
            ExecutionTraceDTO traceB = WorkflowStreamTraceBuilder.buildTrace(
                    ctxB, reqUserId, reqTaskId, effectiveB, "STANDARD", null, objectMapper, null);
            traceA.setComparisonGroupId(comparisonGroupId);
            traceB.setComparisonGroupId(comparisonGroupId);
            // Feign 为阻塞调用，必须在 boundedElastic 线程执行，避免在 reactor-http-nio 上 block()
            return Mono.fromRunnable(() -> {
                try {
                    executionClient.saveTrace(traceA);
                    executionClient.saveTrace(traceB);
                } catch (Exception e) {
                    log.error("保存影子执行 trace 失败", e);
                }
            })
                    .subscribeOn(Schedulers.boundedElastic())
                    .then(Mono.fromCallable(() -> {
                        Map<String, Object> branchAData = new LinkedHashMap<>();
                        branchAData.put("runId", ctxA.getRunId().get());
                        branchAData.put("status", ctxA.getStatus().get());
                        branchAData.put("outputs", ctxA.getOutputs().get());
                        branchAData.put("steps", new ArrayList<>(ctxA.getSteps()));
                        Map<String, Object> branchBData = new LinkedHashMap<>();
                        branchBData.put("runId", ctxB.getRunId().get());
                        branchBData.put("status", ctxB.getStatus().get());
                        branchBData.put("outputs", ctxB.getOutputs().get());
                        branchBData.put("steps", new ArrayList<>(ctxB.getSteps()));
                        Map<String, Object> data = new LinkedHashMap<>();
                        data.put("__shadow_result", true);
                        data.put("branchA", branchAData);
                        data.put("branchB", branchBData);
                        return buildShadowResultEvent(data);
                    }));
        }));
    }

    private ServerSentEvent<String> buildShadowResultEvent(Map<String, Object> data) {
        try {
            String json = objectMapper.writeValueAsString(data);
            return ServerSentEvent.<String>builder().event("shadow_result").data(json).build();
        } catch (Exception e) {
            return ServerSentEvent.<String>builder().event("shadow_result").data("{}").build();
        }
    }

    /**
     * 停止正在运行的流式任务。
     * 调用 Dify POST /workflows/tasks/:task_id/stop，user 需与发起 run 时一致。
     */
    @Override
    public void stopRun(UUID userId, UUID taskId, String difyTaskId) {
        if (userId == null || taskId == null || difyTaskId == null || difyTaskId.isBlank()) {
            throw new BusinessException("bad_request", "userId、taskId、difyTaskId 不能为空");
        }
        TaskDTO task = getTaskOrThrow(taskId);
        if (task.getDifyApiKey() == null || task.getDifyApiKey().isBlank()) {
            throw new BusinessException("dify_api_key_missing", "任务未配置发布态 Dify API Key");
        }
        StopTaskRequest request = new StopTaskRequest();
        request.setUser(userId.toString());
        difyAppWorkflowClient.stopWorkflowTaskBlocking(task.getDifyApiKey(), difyTaskId, request);
    }

    @Override
    public String uploadFile(UUID taskId, UUID userId, Resource fileResource) {
        if (taskId == null || userId == null || fileResource == null) {
            throw new BusinessException("bad_request", "taskId、userId、file 不能为空且文件需有效");
        }
        TaskDTO task = getTaskOrThrow(taskId);
        if (task.getDifyApiKey() == null || task.getDifyApiKey().isBlank()) {
            throw new BusinessException("dify_api_key_missing", "任务未配置发布态 Dify API Key");
        }
        var response = difyAppFilesClient.uploadFileBlocking(task.getDifyApiKey(), fileResource, userId.toString());
        return response != null ? response.getId() : null;
    }

    @Override
    public AppInfoViewDTO getAppInfo(UUID taskId) {
        TaskDTO task = getTaskOrThrow(taskId);
        if (task.getDifyApiKey() == null || task.getDifyApiKey().isBlank()) {
            throw new BusinessException("dify_api_key_missing", "任务未配置发布态 Dify API Key");
        }
        Object info = difyAppInfoClient.getInfoBlocking(task.getDifyApiKey());
        Object site = difyAppInfoClient.getSiteBlocking(task.getDifyApiKey());
        @SuppressWarnings("unchecked")
        Map<String, Object> infoMap = info != null ? objectMapper.convertValue(info, Map.class)
                : Collections.emptyMap();
        @SuppressWarnings("unchecked")
        Map<String, Object> siteMap = site != null ? objectMapper.convertValue(site, Map.class)
                : Collections.emptyMap();
        return new AppInfoViewDTO(infoMap, siteMap);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void resetState(UUID userId, UUID taskId) {
        if (userId == null || taskId == null) throw new IllegalArgumentException("userId 和 taskId 不能为空");
        labWorkflowService.resetProgress(userId, taskId, getTaskOrThrow(taskId));
        log.info("已重置用户 {} 在任务 {} 的演练状态", userId, taskId);
    }

    @Override
    @Transactional
    public void submitTask(UUID userId, UUID taskId) {
        if (userId == null || taskId == null) throw new BusinessException("bad_request", "userId/taskId 不能为空");
        StudentTaskProgress progress = labWorkflowService.getProgress(userId, taskId);
        if (progress == null) throw new BusinessException("progress_not_found", "未找到该任务的进度记录");
        String status = progress.getStatus();
        if (TaskProgressStatus.SUBMITTED.equals(status)) {
            throw new BusinessException("already_submitted", "该任务已提交");
        }
        if (!TaskProgressStatus.IN_PROGRESS.equals(status)) {
            throw new BusinessException("invalid_status", "请先开始任务后再提交");
        }
        TaskDTO task = getTaskOrThrow(taskId);
        if (!stepValidator.canRun(progress, task)) {
            throw new BusinessException("steps_not_completed", "请先完成所有步骤引导后再提交");
        }
        if (progress.getLastRunId() == null || progress.getLastRunId().isBlank()) {
            throw new BusinessException("no_run_yet", "请至少执行一次工作流后再提交");
        }
        progressService.updateStatus(progress.getId(), TaskProgressStatus.SUBMITTED);
        log.info("用户 {} 已提交任务 {}", userId, taskId);
    }

    private TaskDTO getTaskOrThrow(UUID taskId) {
        TaskDTO task = taskClient.getTaskById(taskId);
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

    private Map<String, Object> readAsMap(String json) {
        if (json == null || json.isBlank()) return Collections.emptyMap();
        try {
            return objectMapper.readValue(json, Map.class);
        } catch (Exception e) {
            throw new BusinessException("json_read_failed", "graphData 解析失败: " + e.getMessage());
        }
    }
}
