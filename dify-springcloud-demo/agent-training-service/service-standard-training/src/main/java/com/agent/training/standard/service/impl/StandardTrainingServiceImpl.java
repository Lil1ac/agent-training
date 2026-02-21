package com.agent.training.standard.service.impl;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.execution.client.ExecutionClient;
import com.agent.training.execution.dto.ExecutionTraceDTO;
import com.agent.training.standard.dto.*;
import com.agent.training.standard.entity.StudentStandardState;
import com.agent.training.standard.service.StandardTrainingService;
import com.agent.training.standard.service.StudentStandardStateService;
import com.agent.training.standard.validator.StandardStepValidatorEngine;
import com.agent.training.task.client.TaskClient;
import com.agent.training.task.dto.TaskDTO;
import com.dify.infra.app.appinfo.client.DifyAppInfoClient;
import com.dify.infra.app.appinfo.dto.AppParametersResponse;
import com.dify.infra.app.files.client.DifyAppFilesClient;
import com.dify.infra.app.workflow.client.DifyAppWorkflowClient;
import com.dify.infra.app.workflow.dto.StopTaskRequest;
import com.dify.infra.app.workflow.dto.WorkflowRunRequest;
import com.dify.infra.app.workflow.dto.WorkflowStreamEvent;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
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
        
        // 3. 获取或初始化学生的演练状态 (StudentStandardState)，新建时以老师配置的模板 template_graph 为初始画布，学生一步步完成到 Dify 工作流
        StudentStandardState state = getOrCreateState(userId, taskId, protocol, task);

        // 4. 如果配置了 Dify API Key，尝试获取工作流参数定义
        Map<String, Object> parameters = null;
        if (task.getDifyApiKey() != null && !task.getDifyApiKey().isBlank()) {
            try {
                AppParametersResponse response = difyAppInfoClient.getParametersBlocking(task.getDifyApiKey());
                parameters = objectMapper.convertValue(response, Map.class);
            } catch (Exception e) {
                // 参数获取失败不应阻塞主流程，抛出业务异常供前端感知或降级处理
                throw new BusinessException("dify_parameters_failed", "获取 Dify 参数失败: " + e.getMessage());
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

    /**
     * 运行标准演练工作流 (SSE 流式响应)
     * 前置条件：必须完成所有步骤 (CompletedSteps 覆盖所有 Protocol Steps)。
     * 运行逻辑：直接调用 Dify 发布态应用 (Published App) 的 API；执行在 Dify 内完成。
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

        // 1. 检查是否所有步骤都已完成
        StandardStepProtocolDTO protocol = getProtocolForState(state);
        if (!canRun(state, protocol)) {
            return Flux.error(new BusinessException("standard_not_completed", "标准演练需要先完成所有步骤"));
        }

        // 准备用于记录审计日志的引用对象
        AtomicReference<StringBuilder> fullTextBuilder = new AtomicReference<>(new StringBuilder());
        AtomicReference<String> runIdRef = new AtomicReference<>(null);
        AtomicReference<UUID> workflowIdRef = new AtomicReference<>(null); // 用于捕获 Dify 返回的 workflow_id
        AtomicReference<String> statusRef = new AtomicReference<>("FAILED");
        AtomicReference<Map<String, Object>> outputsRef = new AtomicReference<>(null);
        AtomicReference<Long> startTimeRef = new AtomicReference<>(System.currentTimeMillis());

        // 2. 构建 Dify 运行请求
        WorkflowRunRequest request = new WorkflowRunRequest();
        if (inputs != null) {
            request.setInputs(objectMapper.convertValue(inputs, Map.class));
        } else {
            request.setInputs(Collections.emptyMap());
        }
        request.setResponseMode("streaming");
        request.setUser(userId.toString());

        // 3. 调用 Dify SDK 并处理流式响应
        return difyAppWorkflowClient.runWorkflowStream(task.getDifyApiKey(), request)
                .doOnNext(sse -> {
                    // 解析 SSE 数据以提取审计所需信息（RunID, Outputs, Status）
                    WorkflowStreamEvent event = sse.data();
                    if (event == null) return;
                    try {
                        String eventType = event.getEvent();
                        JsonNode data = event.getData();
                        if (data == null || !data.isObject()) return;

                        if ("workflow_started".equals(eventType)) {
                            String id = data.path("id").asText(null);
                            if (id != null && !id.isBlank()) runIdRef.set(id);

                            String wfId = data.path("workflow_id").asText(null);
                            if (wfId != null && !wfId.isBlank()) {
                                try {
                                    workflowIdRef.set(UUID.fromString(wfId));
                                } catch (Exception e) {
                                    log.warn("Dify 返回的 workflow_id 格式非法: {}", wfId);
                                }
                            }
                        } else if ("text_chunk".equals(eventType)) {
                            String text = data.path("text").asText(null);
                            if (text != null) fullTextBuilder.get().append(text);
                        } else if ("workflow_finished".equals(eventType)) {
                            String id = data.path("id").asText(null);
                            if (id != null && !id.isBlank()) runIdRef.set(id);

                            String status = data.path("status").asText(null);
                            if (status != null) statusRef.set(status.toUpperCase());

                            JsonNode outputs = data.path("outputs");
                            if (outputs != null && outputs.isObject()) {
                                outputsRef.set(objectMapper.convertValue(outputs, Map.class));
                            }
                        }
                    } catch (Exception e) {
                        log.warn("解析 SSE 数据失败(不影响主流程): {}", e.getMessage());
                    }
                })
                .map(sse -> {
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
                })
                .doOnComplete(() -> {
                    // 4. 运行结束后，异步保存审计记录 (ExecutionTrace)
                    long duration = System.currentTimeMillis() - startTimeRef.get();
                    ExecutionTraceDTO trace = new ExecutionTraceDTO();
                    trace.setId(UUID.randomUUID());
                    trace.setUserId(userId);
                    trace.setTaskId(taskId);
                    trace.setWorkflowId(workflowIdRef.get());
                    trace.setStandardStateId(state.getId()); // 关联标准演练状态
                    trace.setRunId(runIdRef.get());
                    trace.setExecutionMode("STANDARD");
                    trace.setStatus(statusRef.get());
                    trace.setDurationMs(duration);
                    try {
                        if (inputs != null) trace.setInputs(objectMapper.valueToTree(inputs));
                        if (outputsRef.get() != null) {
                            trace.setOutputs(objectMapper.valueToTree(outputsRef.get()));
                        } else {
                            Map<String, String> simpleOutput = new HashMap<>();
                            simpleOutput.put("text", fullTextBuilder.get().toString());
                            trace.setOutputs(objectMapper.valueToTree(simpleOutput));
                        }
                    } catch (Exception e) {
                        log.warn("序列化审计数据失败(不影响主流程): {}", e.getMessage());
                    }

                    Mono.fromRunnable(() -> {
                                try {
                                    executionClient.saveTrace(trace);
                                } catch (Exception e) {
                                    log.error("保存审计记录失败", e);
                                }
                            })
                            .subscribeOn(Schedulers.boundedElastic())
                            .subscribe();
                });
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
        Map<String, Object> infoMap = info != null ? objectMapper.convertValue(info, Map.class) : Collections.emptyMap();
        @SuppressWarnings("unchecked")
        Map<String, Object> siteMap = site != null ? objectMapper.convertValue(site, Map.class) : Collections.emptyMap();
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
    private StudentStandardState getOrCreateState(UUID userId, UUID taskId, StandardStepProtocolDTO protocol, TaskDTO task) {
        StudentStandardState state = getOneState(userId, taskId);
        if (state != null) return state;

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
            if (protocol.getMode() == null) protocol.setMode("STANDARD");
            if (protocol.getTaskId() == null) protocol.setTaskId(taskId);
            if (protocol.getVersion() == null) protocol.setVersion("v1");
            if (protocol.getSteps() == null) protocol.setSteps(Collections.emptyList());
            return protocol;
        } catch (Exception e) {
            throw new BusinessException("bad_step_protocol", "standardStepProtocol 解析失败: " + e.getMessage());
        }
    }

    private StandardStepProtocolDTO.StepDTO getCurrentStep(StandardStepProtocolDTO protocol, Integer index) {
        if (protocol == null || protocol.getSteps() == null) return null;
        int i = index != null ? index : 0;
        if (i < 0 || i >= protocol.getSteps().size()) return null;
        return protocol.getSteps().get(i);
    }

    /**
     * 判断是否可以运行
     * 规则：完成的步骤数量 >= 协议定义的总步骤数
     */
    private boolean canRun(StudentStandardState state, StandardStepProtocolDTO protocol) {
        if (protocol == null || protocol.getSteps() == null || protocol.getSteps().isEmpty()) return true;
        int total = protocol.getSteps().size();
        int current = state.getCurrentStepIndex() != null ? state.getCurrentStepIndex() : 0;
        if (current >= total) return true;
        
        List<String> completed = readAsStringList(state.getCompletedSteps());
        int completedCount = 0;
        for (StandardStepProtocolDTO.StepDTO s : protocol.getSteps()) {
            if (s != null && s.getStepId() != null && completed.contains(s.getStepId())) completedCount++;
        }
        return completedCount >= total;
    }

    private StudentStandardStateDTO toDTO(StudentStandardState entity) {
        if (entity == null) return null;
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

    private Object readAsObject(String json) {
        if (json == null || json.isBlank()) return null;
        try {
            return objectMapper.readValue(json, Object.class);
        } catch (Exception e) {
            return null;
        }
    }

    private List<String> readAsStringList(String json) {
        if (json == null || json.isBlank()) return new ArrayList<>();
        try {
            List<?> list = objectMapper.readValue(json, List.class);
            List<String> result = new ArrayList<>();
            for (Object o : list) {
                if (o != null) result.add(String.valueOf(o));
            }
            return result;
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }
}
