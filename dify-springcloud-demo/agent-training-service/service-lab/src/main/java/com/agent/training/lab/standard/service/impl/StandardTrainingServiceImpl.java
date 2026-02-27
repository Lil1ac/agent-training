package com.agent.training.lab.standard.service.impl;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.execution.client.ExecutionClient;
import com.agent.training.execution.dto.ExecutionSnapshotDTO;
import com.agent.training.execution.dto.ExecutionTraceDTO;
import com.agent.training.common.workflow.stream.WorkflowStreamAuditContext;
import com.agent.training.common.workflow.stream.WorkflowStreamEventParser;
import com.agent.training.execution.stream.WorkflowStreamTraceBuilder;
import com.agent.training.lab.standard.dto.*;
import com.agent.training.lab.standard.entity.StudentStandardState;
import com.agent.training.lab.standard.service.StandardTrainingService;
import com.agent.training.lab.standard.service.StudentStandardStateService;
import com.agent.training.lab.standard.debug.DebugSession;
import com.agent.training.lab.standard.debug.DebugSessionManager;
import com.agent.training.lab.standard.hook.HookEngine;
import com.agent.training.lab.standard.hook.HookResult;
import com.agent.training.lab.standard.validator.StandardStepValidatorEngine;
import com.fasterxml.jackson.databind.JsonNode;
import com.agent.training.task.client.TaskClient;
import com.agent.training.task.dto.TaskDTO;
import com.dify.infra.app.common.appinfo.client.DifyAppInfoClient;
import com.dify.infra.app.common.appinfo.dto.AppParametersResponse;
import com.dify.infra.app.common.files.client.DifyAppFilesClient;
import com.dify.infra.app.workflow.run.client.DifyAppWorkflowClient;
import com.dify.infra.app.workflow.run.dto.StopTaskRequest;
import com.dify.infra.app.workflow.run.dto.WorkflowRunRequest;
import com.dify.infra.app.workflow.run.dto.WorkflowStreamEvent;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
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
    private StudentStandardStateService stateService;

    @Autowired
    private TaskClient taskClient;

    @Autowired
    private ExecutionClient executionClient;

    @Autowired
    private DifyAppWorkflowClient difyAppWorkflowClient;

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

    // 步骤校验引擎，负责执行具体的校验逻辑（如节点数量、连线关系、参数匹配等）
    private final StandardStepValidatorEngine validatorEngine = new StandardStepValidatorEngine();

    /**
     * 获取标准演练视图数据
     * 包括：任务基本信息、图配置、Step Protocol（步骤协议）、学生当前的演练状态。
     * 如果任务配置了 Dify API Key，还会预加载 Dify 的工作流参数（Inputs）。
     */
    @Override
    public StandardTrainingViewDTO getView(UUID userId, UUID taskId) {
        // 1. 获取任务信息
        TaskDTO task = getTaskOrThrow(taskId);

        // 2. 解析任务定义的步骤协议 (Step Protocol)
        StandardStepProtocolDTO protocol = parseProtocol(task, taskId);

        // 3. 获取或初始化学生的演练状态 (StudentStandardState)，新建时以老师配置的模板 template_graph
        // 为初始画布，学生一步步完成到 Dify 工作流
        StudentStandardState state = getOrCreateState(userId, taskId, protocol, task);

        // 4. 如果配置了 Dify API Key，尝试获取工作流参数定义；失败时仅记录日志、不抛异常，避免首页/看板因 401 等无法加载
        Map<String, Object> parameters = null;
        if (task.getDifyApiKey() != null && !task.getDifyApiKey().isBlank()) {
            try {
                AppParametersResponse response = difyAppInfoClient.getParametersBlocking(task.getDifyApiKey());
                parameters = objectMapper.convertValue(response, Map.class);
            } catch (Exception e) {
                log.warn("获取 Dify 参数失败，任务 name={}, taskId={}，将不返回 parameters: {}", task.getName(), taskId, e.getMessage());
                // 不抛异常：首页会为每个任务调用 getView 取步骤进度，任一任务 Key 无效会导致整页报错；标准演练页仍可进入，仅输入参数为空
            }
        }

        // 5. 组装视图 DTO 返回
        StandardTrainingViewDTO view = new StandardTrainingViewDTO();
        view.setTaskId(taskId);
        view.setTaskName(task.getName());
        view.setTaskDescription(task.getDescription());
        view.setDifficulty(task.getDifficulty());
        view.setTaskGraphData(task.getTemplateGraph()); // 任务底图（模板）
        view.setProtocol(protocol);
        view.setState(toDTO(state));
        view.setParameters(parameters);
        view.setTestCases(task.getTestCases() != null ? task.getTestCases() : Collections.emptyList());
        return view;
    }

    /**
     * 保存学生当前的图数据草稿
     * 仅保存数据，不触发任何校验。
     */
    @Override
    @Transactional
    public StudentStandardStateDTO saveGraph(SaveStandardGraphRequest request) {
        if (request == null || request.getUserId() == null || request.getTaskId() == null) {
            throw new BusinessException("bad_request", "userId/taskId 不能为空");
        }

        // 校验任务是否存在
        TaskDTO task = getTaskOrThrow(request.getTaskId());
        StandardStepProtocolDTO protocol = parseProtocol(task, request.getTaskId());

        // 获取当前状态并更新图数据
        StudentStandardState state = getOrCreateState(request.getUserId(), request.getTaskId(), protocol, task);
        state.setGraphData(writeAsStringOrNull(request.getGraphData()));
        stateService.updateById(state);

        return toDTO(state);
    }

    /**
     * 校验当前步骤
     * 根据当前所处的步骤索引 (CurrentStepIndex)，加载对应的校验规则，并对当前的图数据进行检查。
     * 优先使用请求中传入的 graphData（实时画布数据），如果未传则使用数据库中的 graphData。
     */
    @Override
    public StepValidationResultDTO validateCurrentStep(StepActionRequest request) {
        // 1. 加载状态
        StudentStandardState state = loadStateOrThrow(request);

        Map<String, Object> graphData;
        if (request.getGraphData() != null) {
            // 优先使用前端传来的实时数据进行校验，解决"做完了但没保存/没点完成导致校验不通过"的问题
            try {
                graphData = objectMapper.convertValue(request.getGraphData(), Map.class);
            } catch (Exception e) {
                log.warn("Failed to convert request graphData to Map", e);
                // 尝试作为 JSON 字符串解析
                if (request.getGraphData() instanceof String str) {
                    graphData = readAsMap(str);
                } else {
                    throw new BusinessException("invalid_graph_data", "图数据格式错误");
                }
            }
        } else {
            // 回退使用数据库中的存盘数据
            graphData = readAsMap(state.getGraphData());
        }

        // 2. 获取协议（包含版本自适应逻辑）
        StandardStepProtocolDTO protocol = getProtocolForState(state);

        // 3. 获取当前步骤配置
        StandardStepProtocolDTO.StepDTO step = getCurrentStep(protocol, state.getCurrentStepIndex());

        // 4. 执行校验
        return validatorEngine.validate(step, graphData);
    }

    /**
     * 完成当前步骤并进入下一步
     * 必须先通过校验，才能更新 CompletedSteps 并增加 CurrentStepIndex。
     */
    @Override
    @Transactional
    public StudentStandardStateDTO completeCurrentStep(StepActionRequest request) {
        StudentStandardState state = loadStateOrThrow(request);

        // 允许在完成步骤的同时提交最新的图数据
        if (request != null && request.getGraphData() != null) {
            state.setGraphData(writeAsStringOrNull(request.getGraphData()));
        }

        StandardStepProtocolDTO protocol = getProtocolForState(state);
        StandardStepProtocolDTO.StepDTO step = getCurrentStep(protocol, state.getCurrentStepIndex());
        Map<String, Object> graphData = readAsMap(state.getGraphData());

        // 1. 强制执行校验
        StepValidationResultDTO validation = validatorEngine.validate(step, graphData);
        if (!validation.isPassed()) {
            throw new BusinessException("step_validation_failed", "当前步骤校验未通过");
        }

        // 2. 记录已完成的步骤 ID
        if (step != null && step.getStepId() != null) {
            List<String> completed = readAsStringList(state.getCompletedSteps());
            if (!completed.contains(step.getStepId())) {
                completed.add(step.getStepId());
            }
            state.setCompletedSteps(writeAsStringOrNull(completed));
        }

        // 3. 推进步骤索引 (Index + 1)
        int nextIndex = (state.getCurrentStepIndex() != null ? state.getCurrentStepIndex() : 0) + 1;
        state.setCurrentStepIndex(nextIndex);
        stateService.updateById(state);

        return toDTO(state);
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

    private void saveExecutionTraceAsync(UUID userId, UUID taskId, StudentStandardState state, Object inputs,
            WorkflowStreamAuditContext ctx) {
        saveExecutionTraceAsync(userId, taskId, state, inputs, ctx, null);
    }

    private void saveExecutionTraceAsync(UUID userId, UUID taskId, StudentStandardState state, Object inputs,
            WorkflowStreamAuditContext ctx, UUID traceId) {
        ExecutionTraceDTO trace = WorkflowStreamTraceBuilder.buildTrace(
                ctx, userId, taskId, inputs, "STANDARD", state.getId(), null, objectMapper);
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
     * 前置条件：必须完成所有步骤 (CompletedSteps 覆盖所有 Protocol Steps)。
     * 运行逻辑：Pre-Hook 修改 inputs -> 调用 Dify 发布态 API -> Post-Hook 质检，若有警告则追加 hook_warning 事件。
     */
    @Override
    public Flux<ServerSentEvent<String>> runStream(UUID userId, UUID taskId, Object inputs) {
        TaskDTO task = getTaskOrThrow(taskId);
        if (task.getDifyApiKey() == null || task.getDifyApiKey().isBlank()) {
            return Flux.error(new BusinessException("dify_api_key_missing", "任务未配置发布态 Dify API Key"));
        }
        StudentStandardState state = getOneState(userId, taskId);
        if (state == null) {
            return Flux.error(new BusinessException("standard_state_not_found", "未找到标准演练进度记录"));
        }
        StandardStepProtocolDTO protocol = getProtocolForState(state);
        if (!canRun(state, protocol)) {
            return Flux.error(new BusinessException("standard_not_completed", "标准演练需要先完成所有步骤"));
        }

        Map<String, Object> rawInputs = inputs != null ? objectMapper.convertValue(inputs, Map.class) : new LinkedHashMap<>();
        Object hooksConfig = protocol != null && protocol.getHooks() != null ? protocol.getHooks() : null;
        @SuppressWarnings("unchecked")
        Object preHooks = hooksConfig instanceof Map ? ((Map<String, Object>) hooksConfig).get("pre") : null;
        HookResult preResult = hookEngine.applyPreHooks(rawInputs, preHooks);
        Map<String, Object> effectiveInputs = preResult.getModifiedInputs() != null ? preResult.getModifiedInputs() : rawInputs;

        WorkflowRunRequest request = buildWorkflowRunRequest(userId, effectiveInputs);
        WorkflowStreamAuditContext ctx = new WorkflowStreamAuditContext();
        WorkflowStreamEventParser parser = new WorkflowStreamEventParser(objectMapper);
        AtomicReference<HookResult> postHookResult = new AtomicReference<>(HookResult.empty());
        UUID traceId = UUID.randomUUID();

        Flux<ServerSentEvent<String>> mainFlux = difyAppWorkflowClient.runWorkflowStream(task.getDifyApiKey(), request)
                .doOnNext(sse -> {
                    WorkflowStreamEvent ev = sse.data();
                    if (ev != null) {
                        parser.parseEvent(ev.getEvent(), ev.getData(), ctx);
                        if ("node_finished".equals(ev.getEvent()) && ev.getData() != null) {
                            JsonNode data = ev.getData();
                            String nodeId = data.has("node_id") ? data.get("node_id").asText(null) : null;
                            int nodeIndex = data.has("index") ? data.get("index").asInt(0) : 0;
                            Map<String, Object> nodeInputs = data.has("inputs") ? objectMapper.convertValue(data.get("inputs"), Map.class) : Collections.emptyMap();
                            Map<String, Object> nodeOutputs = data.has("outputs") ? objectMapper.convertValue(data.get("outputs"), Map.class) : Collections.emptyMap();
                            if (nodeId != null) saveSnapshotAsync(traceId, userId, taskId, nodeId, nodeIndex, nodeInputs, nodeOutputs);
                        }
                        if ("workflow_finished".equals(ev.getEvent())) {
                            @SuppressWarnings("unchecked")
                            Object postHooks = hooksConfig instanceof Map ? ((Map<String, Object>) hooksConfig).get("post") : null;
                            Map<String, Object> out = ctx.getOutputs().get();
                            HookResult pr = hookEngine.applyPostHooks(out, postHooks, effectiveInputs);
                            postHookResult.set(pr != null ? pr : HookResult.empty());
                        }
                    }
                })
                .map(this::toServerSentEvent)
                .doOnComplete(() -> saveExecutionTraceAsync(userId, taskId, state, effectiveInputs, ctx, traceId));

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
        if (task.getDifyApiKey() == null || task.getDifyApiKey().isBlank()) {
            return Flux.error(new BusinessException("dify_api_key_missing", "任务未配置发布态 Dify API Key"));
        }
        StudentStandardState state = getOneState(userId, taskId);
        if (state == null) {
            return Flux.error(new BusinessException("standard_state_not_found", "未找到标准演练进度记录"));
        }
        StandardStepProtocolDTO protocol = getProtocolForState(state);
        if (!canRun(state, protocol)) {
            return Flux.error(new BusinessException("standard_not_completed", "标准演练需要先完成所有步骤"));
        }

        Map<String, Object> rawInputs = request.getInputs() != null ? objectMapper.convertValue(request.getInputs(), Map.class) : new LinkedHashMap<>();
        Object hooksConfig = protocol != null && protocol.getHooks() != null ? protocol.getHooks() : null;
        @SuppressWarnings("unchecked")
        Object preHooks = hooksConfig instanceof Map ? ((Map<String, Object>) hooksConfig).get("pre") : null;
        HookResult preResult = hookEngine.applyPreHooks(rawInputs, preHooks);
        Map<String, Object> effectiveInputs = preResult.getModifiedInputs() != null ? preResult.getModifiedInputs() : rawInputs;

        WorkflowRunRequest runRequest = buildWorkflowRunRequest(userId, effectiveInputs);
        WorkflowStreamAuditContext ctx = new WorkflowStreamAuditContext();
        WorkflowStreamEventParser parser = new WorkflowStreamEventParser(objectMapper);

        UUID sessionId = UUID.randomUUID();
        Set<String> breakpoints = request.getBreakpoints() != null && !request.getBreakpoints().isEmpty()
                ? new LinkedHashSet<>(request.getBreakpoints()) : Set.of();
        Sinks.Many<ServerSentEvent<String>> sink = Sinks.many().unicast().onBackpressureBuffer();
        DebugSession session = debugSessionManager.createSession(sessionId, breakpoints, sink);

        ServerSentEvent<String> sessionEvent = buildDebugSessionEvent(sessionId);
        Flux<ServerSentEvent<WorkflowStreamEvent>> difyFlux = difyAppWorkflowClient.runWorkflowStream(task.getDifyApiKey(), runRequest);

        Flux<ServerSentEvent<String>> mainFlux = sink.asFlux();
        return Flux.just(sessionEvent)
                .concatWith(mainFlux)
                .doOnSubscribe(ignore -> {
                    difyFlux.subscribe(
                            sse -> {
                                WorkflowStreamEvent ev = sse.data();
                                if (ev != null) parser.parseEvent(ev.getEvent(), ev.getData(), ctx);
                                ServerSentEvent<String> strSse = toServerSentEvent(sse);
                                if (session.getState() == DebugSession.State.PAUSED) {
                                    session.bufferEvent(strSse);
                                    return;
                                }
                                if ("node_finished".equals(ev != null ? ev.getEvent() : null) && ev != null && ev.getData() != null) {
                                    JsonNode data = ev.getData();
                                    String nodeId = data.has("node_id") ? data.get("node_id").asText(null) : null;
                                    if (session.hasBreakpoint(nodeId)) {
                                        session.setCurrentNodeId(nodeId);
                                        sink.tryEmitNext(strSse);
                                        sink.tryEmitNext(buildDebugPausedEvent(nodeId, ev.getData()));
                                        session.setState(DebugSession.State.PAUSED);
                                        return;
                                    }
                                }
                                if ("workflow_finished".equals(ev != null ? ev.getEvent() : null)) {
                                    session.setState(DebugSession.State.COMPLETED);
                                }
                                sink.tryEmitNext(strSse);
                            },
                            err -> sink.tryEmitError(err),
                            () -> {
                                saveExecutionTraceAsync(userId, taskId, state, effectiveInputs, ctx);
                                if (session.getState() == DebugSession.State.PAUSED) {
                                    session.setSourceCompleted(true);
                                } else {
                                    sink.tryEmitComplete();
                                }
                            }
                    );
                })
                .doOnCancel(() -> debugSessionManager.removeSession(sessionId));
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

    private ServerSentEvent<String> buildDebugPausedEvent(String nodeId, JsonNode data) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("__debug_paused", true);
        payload.put("node_id", nodeId);
        if (data != null && data.isObject()) {
            if (data.has("title")) payload.put("title", data.get("title").asText(null));
            payload.put("observation", data.has("outputs")
                    ? objectMapper.convertValue(data.get("outputs"), Object.class) : null);
        }
        try {
            return ServerSentEvent.<String>builder().event("debug_paused").data(objectMapper.writeValueAsString(payload)).build();
        } catch (Exception e) {
            return ServerSentEvent.<String>builder().event("debug_paused").data("{\"__debug_paused\":true,\"node_id\":\"" + nodeId + "\"}").build();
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
        return runStream(request.getUserId(), request.getTaskId(), baseInputs);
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
        StudentStandardState state = getOneState(request.getUserId(), request.getTaskId());
        if (state == null) {
            return Flux.error(new BusinessException("standard_state_not_found", "未找到标准演练进度记录"));
        }
        StandardStepProtocolDTO protocol = getProtocolForState(state);
        if (!canRun(state, protocol)) {
            return Flux.error(new BusinessException("standard_not_completed", "标准演练需要先完成所有步骤"));
        }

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
        final UUID stateId = state.getId();
        final WorkflowRunRequest runRequestA = buildWorkflowRunRequest(reqUserId, effectiveA);
        final WorkflowRunRequest runRequestB = buildWorkflowRunRequest(reqUserId, effectiveB);

        Mono<WorkflowStreamAuditContext> branchA = Mono.fromCallable(() ->
                runWorkflowAndCollectContext(apiKey, runRequestA))
                .subscribeOn(Schedulers.boundedElastic());
        Mono<WorkflowStreamAuditContext> branchB = Mono.fromCallable(() ->
                runWorkflowAndCollectContext(apiKey, runRequestB))
                .subscribeOn(Schedulers.boundedElastic());

        return Mono.zip(branchA, branchB)
                .flatMap(tuple -> {
                    WorkflowStreamAuditContext ctxA = tuple.getT1();
                    WorkflowStreamAuditContext ctxB = tuple.getT2();
                    ExecutionTraceDTO traceA = WorkflowStreamTraceBuilder.buildTrace(
                            ctxA, reqUserId, reqTaskId, effectiveA, "STANDARD", stateId, null, objectMapper);
                    ExecutionTraceDTO traceB = WorkflowStreamTraceBuilder.buildTrace(
                            ctxB, reqUserId, reqTaskId, effectiveB, "STANDARD", stateId, null, objectMapper);
                    traceA.setComparisonGroupId(comparisonGroupId);
                    traceB.setComparisonGroupId(comparisonGroupId);
                    try {
                        executionClient.saveTrace(traceA);
                        executionClient.saveTrace(traceB);
                    } catch (Exception e) {
                        log.error("保存影子执行 trace 失败", e);
                    }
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
                    return Mono.just(buildShadowResultEvent(data));
                })
                .flux();
    }

    private WorkflowStreamAuditContext runWorkflowAndCollectContext(String apiKey, WorkflowRunRequest runRequest) {
        WorkflowStreamAuditContext ctx = new WorkflowStreamAuditContext();
        WorkflowStreamEventParser parser = new WorkflowStreamEventParser(objectMapper);
        difyAppWorkflowClient.runWorkflowStream(apiKey, runRequest)
                .doOnNext(sse -> {
                    if (sse.data() != null)
                        parser.parseEvent(sse.data().getEvent(), sse.data().getData(), ctx);
                })
                .blockLast();
        return ctx;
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

    /**
     * 重置学生当前任务的演练状态
     * 删除数据库中的状态记录，下次加载时将重新初始化。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void resetState(UUID userId, UUID taskId) {
        if (userId == null || taskId == null) {
            throw new IllegalArgumentException("userId 和 taskId 不能为空");
        }

        QueryWrapper<StudentStandardState> query = new QueryWrapper<>();
        query.eq("user_id", userId).eq("task_id", taskId);
        boolean removed = stateService.remove(query);

        if (removed) {
            log.info("已重置用户 {} 在任务 {} 的演练状态", userId, taskId);
        } else {
            log.warn("重置状态时未找到记录: userId={}, taskId={}", userId, taskId);
        }
    }

    // --- 辅助方法 ---

    private TaskDTO getTaskOrThrow(UUID taskId) {
        TaskDTO task = taskClient.getTaskById(taskId);
        if (task == null) {
            throw new BusinessException("task_not_found", "未找到任务: " + taskId);
        }
        return task;
    }

    private StudentStandardState loadStateOrThrow(StepActionRequest request) {
        if (request == null || request.getUserId() == null || request.getTaskId() == null) {
            throw new BusinessException("bad_request", "userId/taskId 不能为空");
        }
        StudentStandardState state = getOneState(request.getUserId(), request.getTaskId());
        if (state == null) {
            throw new BusinessException("standard_state_not_found", "未找到标准演练进度记录");
        }
        return state;
    }

    private StudentStandardState getOneState(UUID userId, UUID taskId) {
        return stateService.getOne(new QueryWrapper<StudentStandardState>()
                .eq("user_id", userId)
                .eq("task_id", taskId)
                .eq("deleted", 0));
    }

    /**
     * 获取或创建学生标准演练状态。
     * 新建时以老师配置的模板 template_graph 作为初始 graph_data，学生从模板起步，按步骤协议一步步完成到 Dify 工作流形式。
     * 若未配置模板则使用空图（nodes/edges 为空），由步骤引导学生从零搭建。
     */
    private StudentStandardState getOrCreateState(UUID userId, UUID taskId, StandardStepProtocolDTO protocol,
            TaskDTO task) {
        StudentStandardState state = getOneState(userId, taskId);
        if (state != null)
            return state;

        String initialGraphData = null;
        if (task != null && task.getTemplateGraph() != null && !task.getTemplateGraph().isEmpty()) {
            try {
                initialGraphData = objectMapper.writeValueAsString(task.getTemplateGraph());
            } catch (Exception e) {
                log.warn("Failed to serialize template_graph as initial graph_data", e);
            }
        }
        if (initialGraphData == null) {
            try {
                Map<String, Object> emptyGraph = new HashMap<>();
                emptyGraph.put("nodes", new ArrayList<>());
                emptyGraph.put("edges", new ArrayList<>());
                initialGraphData = objectMapper.writeValueAsString(emptyGraph);
            } catch (Exception e) {
                log.warn("Failed to serialize empty graph", e);
            }
        }

        StudentStandardState created = new StudentStandardState();
        created.setId(UUID.randomUUID());
        created.setUserId(userId);
        created.setTaskId(taskId);
        created.setCurrentStepIndex(0);
        created.setCompletedSteps(writeAsStringOrNull(new ArrayList<>()));
        created.setGraphData(initialGraphData);
        created.setProtocolVersion(protocol != null && protocol.getVersion() != null ? protocol.getVersion() : "v1");
        created.setDeleted(0);
        stateService.save(created);
        return created;
    }

    /**
     * 获取状态对应的协议，并处理版本不一致问题
     * 如果任务的协议版本更新了，这里会自动更新学生状态中的版本号，避免"版本不一致"错误阻塞用户。
     */
    private StandardStepProtocolDTO getProtocolForState(StudentStandardState state) {
        TaskDTO task = getTaskOrThrow(state.getTaskId());
        StandardStepProtocolDTO protocol = parseProtocol(task, state.getTaskId());
        String version = protocol != null ? protocol.getVersion() : null;

        // 版本自动同步逻辑
        if (version != null && state.getProtocolVersion() != null && !state.getProtocolVersion().equals(version)) {
            log.warn("Step Protocol version mismatch (state: {}, task: {}). Auto-updating state version to match task.",
                    state.getProtocolVersion(), version);
            state.setProtocolVersion(version);
            stateService.updateById(state);
        }
        return protocol;
    }

    private StandardStepProtocolDTO parseProtocol(TaskDTO task, UUID taskId) {
        Object raw = task.getStandardStepProtocol();
        if (raw == null) {
            StandardStepProtocolDTO empty = new StandardStepProtocolDTO();
            empty.setMode("STANDARD");
            empty.setTaskId(taskId);
            empty.setVersion("v1");
            empty.setSteps(Collections.emptyList());
            return empty;
        }
        try {
            StandardStepProtocolDTO protocol = objectMapper.convertValue(raw, StandardStepProtocolDTO.class);
            if (protocol.getMode() == null)
                protocol.setMode("STANDARD");
            if (protocol.getTaskId() == null)
                protocol.setTaskId(taskId);
            if (protocol.getVersion() == null)
                protocol.setVersion("v1");
            if (protocol.getSteps() == null)
                protocol.setSteps(Collections.emptyList());
            return protocol;
        } catch (Exception e) {
            throw new BusinessException("bad_step_protocol", "standardStepProtocol 解析失败: " + e.getMessage());
        }
    }

    private StandardStepProtocolDTO.StepDTO getCurrentStep(StandardStepProtocolDTO protocol, Integer index) {
        if (protocol == null || protocol.getSteps() == null)
            return null;
        int i = index != null ? index : 0;
        if (i < 0 || i >= protocol.getSteps().size())
            return null;
        return protocol.getSteps().get(i);
    }

    /**
     * 判断是否可以运行
     * 规则：完成的步骤数量 >= 协议定义的总步骤数
     */
    private boolean canRun(StudentStandardState state, StandardStepProtocolDTO protocol) {
        if (protocol == null || protocol.getSteps() == null || protocol.getSteps().isEmpty())
            return true;
        int total = protocol.getSteps().size();
        int current = state.getCurrentStepIndex() != null ? state.getCurrentStepIndex() : 0;
        if (current >= total)
            return true;

        List<String> completed = readAsStringList(state.getCompletedSteps());
        int completedCount = 0;
        for (StandardStepProtocolDTO.StepDTO s : protocol.getSteps()) {
            if (s != null && s.getStepId() != null && completed.contains(s.getStepId()))
                completedCount++;
        }
        return completedCount >= total;
    }

    private StudentStandardStateDTO toDTO(StudentStandardState entity) {
        if (entity == null)
            return null;
        StudentStandardStateDTO dto = new StudentStandardStateDTO();
        dto.setId(entity.getId());
        dto.setUserId(entity.getUserId());
        dto.setTaskId(entity.getTaskId());
        dto.setCurrentStepIndex(entity.getCurrentStepIndex());
        dto.setProtocolVersion(entity.getProtocolVersion());
        dto.setCreatedAt(entity.getCreatedAt());
        dto.setUpdatedAt(entity.getUpdatedAt());
        dto.setCompletedSteps(readAsStringList(entity.getCompletedSteps()));
        dto.setGraphData(readAsObject(entity.getGraphData()));
        return dto;
    }

    private String writeAsStringOrNull(Object value) {
        if (value == null)
            return null;
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            throw new BusinessException("json_write_failed", "JSON 序列化失败: " + e.getMessage());
        }
    }

    private Map<String, Object> readAsMap(String json) {
        if (json == null || json.isBlank())
            return Collections.emptyMap();
        try {
            return objectMapper.readValue(json, Map.class);
        } catch (Exception e) {
            throw new BusinessException("json_read_failed", "graphData 解析失败: " + e.getMessage());
        }
    }

    private Object readAsObject(String json) {
        if (json == null || json.isBlank())
            return null;
        try {
            return objectMapper.readValue(json, Object.class);
        } catch (Exception e) {
            return null;
        }
    }

    private List<String> readAsStringList(String json) {
        if (json == null || json.isBlank())
            return new ArrayList<>();
        try {
            List<?> list = objectMapper.readValue(json, List.class);
            List<String> result = new ArrayList<>();
            for (Object o : list) {
                if (o != null)
                    result.add(String.valueOf(o));
            }
            return result;
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }
}
