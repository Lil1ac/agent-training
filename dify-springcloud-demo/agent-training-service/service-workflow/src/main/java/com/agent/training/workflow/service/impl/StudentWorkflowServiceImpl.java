package com.agent.training.workflow.service.impl;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.workflow.dto.StudentWorkflowRunDTO;
import com.agent.training.workflow.dto.StudentWorkflowDTO;

import com.agent.training.task.client.TaskClient;
import com.agent.training.task.dto.TaskDTO;
import com.agent.training.user.client.UserClient;
import com.agent.training.user.dto.UserDTO;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.agent.training.workflow.entity.StudentWorkflow;
import com.agent.training.workflow.mapper.StudentWorkflowMapper;
import com.agent.training.workflow.service.StudentWorkflowService;
import com.agent.training.execution.dto.ExecutionTraceDTO;
import com.agent.training.execution.client.ExecutionClient;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import com.agent.training.workflow.service.WorkflowAdapter;
import com.agent.training.workflow.service.validation.TaskConfigValidator;
import com.dify.infra.console.converter.DifyWorkflowConverter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.dify.infra.console.client.DifyWorkflowClient;
import com.dify.infra.console.model.DifyWorkflowDraft;
import com.dify.infra.console.response.DifyWorkflowRunResponse;
import com.dify.infra.console.request.DifyWorkflowRunRequest;
import org.springframework.http.codec.ServerSentEvent;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import java.util.concurrent.atomic.AtomicReference;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.time.Instant;
import java.time.Duration;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.transaction.annotation.Transactional;

@Service
@Slf4j
public class StudentWorkflowServiceImpl extends ServiceImpl<StudentWorkflowMapper, StudentWorkflow> implements StudentWorkflowService {

    // @Autowired
    // private Converter converter;

    @Autowired
    private ExecutionClient executionClient;

    @Autowired
    private TaskClient taskClient;

    @Autowired
    private UserClient userClient;

    @Autowired
    private DifyWorkflowClient difyWorkflowClient;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private DifyWorkflowConverter difyWorkflowConverter;

    @Autowired
    private TaskConfigValidator taskConfigValidator;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    private static final String RUN_LOCK_KEY_PREFIX = "agent-training:workflow:run:";
    private static final Duration RUN_LOCK_TTL = Duration.ofSeconds(10);

    @Override
    public List<StudentWorkflowDTO> getStudentWorkflowList(UUID userId, UUID taskId) {
        log.info("获取学生工作流列表: userId={}, taskId={}", userId, taskId);
        QueryWrapper<StudentWorkflow> queryWrapper = new QueryWrapper<>();
        if (userId != null) {
            queryWrapper.eq("user_id", userId);
        }
        if (taskId != null) {
            queryWrapper.eq("task_id", taskId);
        }
        return list(queryWrapper).stream()
                .map(this::convertToDTO)
                .collect(java.util.stream.Collectors.toList());
    }

    @Override
    public StudentWorkflowDTO getOrCreateStudentWorkflow(UUID userId, UUID taskId) {
        // 1. 查库
        log.info("查询或创建学生工作流: userId={}, taskId={}", userId, taskId);
        QueryWrapper<StudentWorkflow> queryWrapper = new QueryWrapper<>();
        queryWrapper.eq("user_id", userId)
        .eq("task_id", taskId)
        .eq("deleted", 0);
        StudentWorkflow studentWorkflow = getOne(queryWrapper);

        log.info("查询到的学生工作流: {}", studentWorkflow);
        // 3. 如果不存在，创建一条“纯净”的记录并存入数据库
        if (studentWorkflow == null) {
            log.info("学生工作流不存在，创建空白进度记录");
            studentWorkflow = new StudentWorkflow();
            studentWorkflow.setId(UUID.randomUUID());
            studentWorkflow.setUserId(userId);
            studentWorkflow.setTaskId(taskId);
            studentWorkflow.setName("学生工作流进度");
            studentWorkflow.setDeleted(0);
            studentWorkflow.setCompletedSteps("[]");

            // 关键点：数据库里存 null，表示学生还没有任何自定义修改
            studentWorkflow.setGraphData(null);

            save(studentWorkflow);
            log.info("空白进度记录已持久化，id={}", studentWorkflow.getId());
        }

        // 4. 判断当前的 graphData 是否为空（包括数据库刚查出来的或新创建的）
        // 如果为空，说明学生还没改过，或者刚开始做，我们需要“借用”老师的模板返回给前端
        if (isGraphEmpty(studentWorkflow.getGraphData())) {
            log.info("检测到学生进度为空，准备从 Task 模板加载数据展示");
            try {
                TaskDTO task = taskClient.getTaskById(taskId);
                if (task != null && task.getTemplateGraph() != null) {
                    // 注意：这里只是 set 到返回对象中，不要再执行 save()！
                    // 这样保证了数据库里依然是空的，实现了“动态加载模板”的效果
                    studentWorkflow.setGraphData(objectMapper.writeValueAsString(task.getTemplateGraph()));
                    log.info("动态装载教师模板成功");
                }
            } catch (Exception e) {
                log.error("获取任务模板失败", e);
                // 发生异常时保持原样（可能是 null 或空 Map），让前端去处理 fallback
            }
        } else {
            log.info("加载学生自定义保存的工作流数据");
        }        return convertToDTO(studentWorkflow);
    }

    /**
     * 杈呭姪鏂规硶锛氬垽鏂浘鏁版嵁鏄惁鐪熸涓虹┖
     */
    private boolean isGraphEmpty(String graphData) {
        if (graphData == null || graphData.isEmpty()) return true;
        try {
            JsonNode node = objectMapper.readTree(graphData);
            if (node.isObject()) {
                if (node.isEmpty()) return true;
                if (node.has("nodes")) {
                    return node.get("nodes").isEmpty();
                }
            }
        } catch (Exception e) {
            // 瑙ｆ瀽澶辫触瑙嗕负闈炵┖锛堝彲鑳芥槸鑴忔暟鎹紝浣嗕笉鏄?鏃?锛?            return false;
        }
        return false;
    }

    @Override
    public StudentWorkflowDTO getStudentWorkflowById(UUID id) {
        log.info("根据ID获取学生工作流: id={}", id);
        return convertToDTO(getById(id));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public StudentWorkflowDTO saveStudentWorkflow(StudentWorkflow workflow) {
        log.info("保存学生工作流: workflow={}", workflow);

        // 补全 TaskID 以便进行校验
        if (workflow.getTaskId() == null && workflow.getId() != null) {
            StudentWorkflow existing = getById(workflow.getId());
            if (existing != null) {
                workflow.setTaskId(existing.getTaskId());
                // 如果 userId 丢失也补全
                if (workflow.getUserId() == null) {
                    workflow.setUserId(existing.getUserId());
                }
            }
        }

        if (workflow.getTaskId() == null) {
            throw new BusinessException("bad_request", "taskId 不能为空");
        }

        TaskDTO task = taskClient.getTaskById(workflow.getTaskId());
        if (task == null) {
            throw new BusinessException("task_not_found", "未找到任务: " + workflow.getTaskId());
        }

        if (workflow.getGraphData() != null) {
            try {
                Map<String, Object> graphWrapper = objectMapper.readValue(workflow.getGraphData(), Map.class);
                taskConfigValidator.validate(task, graphWrapper);
            } catch (BusinessException e) {
                throw e;
            } catch (Exception e) {
                throw new BusinessException("bad_graph_data", "graphData 解析失败: " + e.getMessage());
            }
        }

        // 废弃 mergeWorkflow，直接全量覆盖保存
        // 前端已经保证了数据结构的完整性和正确性 (Dify DSL)
        // 后端不再做业务合并，仅负责透传存储

        saveOrUpdate(workflow);
        return convertToDTO(workflow);
    }

    @Override
    public StudentWorkflowRunDTO executeStudentWorkflow(StudentWorkflowRunDTO runDTO) {
        UUID userId = runDTO.getUserId();
        UUID taskId = runDTO.getTaskId();
        
        log.info("执行学生工作流: userId={}, taskId={}", userId, taskId);

        String runLockKey = RUN_LOCK_KEY_PREFIX + userId;
        if (!tryAcquireRunLock(runLockKey)) {
            throw new BusinessException("workflow_running", "该学生已有正在运行的实验，请稍后重试");
        }

        try {
            // 1. 获取Task信息（用于校验/展示）
            TaskDTO task = taskClient.getTaskById(taskId);
            if (task == null) {
                throw new BusinessException("task_not_found", "未找到任务: " + taskId);
            }

            // 2. 确保学生拥有专属 Dify App（自由实验模式）
            UserDTO user = userClient.ensureDifyApp(userId);
            String difyAppId = user != null ? user.getDifyAppId() : null;
            if (difyAppId == null || difyAppId.isBlank()) {
                throw new BusinessException("dify_app_not_bound", "学生未绑定 Dify App，且自动创建失败");
            }

            // 3. 直接使用前端传来的 graph
            Map<String, Object> targetGraph = runDTO.getGraph();

            taskConfigValidator.validate(task, targetGraph);

            // ... (获取或创建 StudentWorkflow) ...
            QueryWrapper<StudentWorkflow> queryWrapper = new QueryWrapper<>();
            queryWrapper.eq("user_id", userId).eq("task_id", taskId).eq("deleted", 0);
            StudentWorkflow studentWorkflow = getOne(queryWrapper);
            if (studentWorkflow == null) {
                studentWorkflow = new StudentWorkflow();
                studentWorkflow.setUserId(userId);
                studentWorkflow.setTaskId(taskId);
                studentWorkflow.setName("学生工作流");
                studentWorkflow.setDeleted(0);
                save(studentWorkflow);
            }
            try {
                studentWorkflow.setGraphData(objectMapper.writeValueAsString(targetGraph));
            } catch (Exception e) {
                log.error("序列化图数据时出错", e);
            }
            updateById(studentWorkflow);

            // ... (同步逻辑) ...
            try {
                String currentHash = null;
                try {
                    DifyWorkflowDraft currentDraft = difyWorkflowClient.getWorkflowDraft(difyAppId);
                    if (currentDraft != null) currentHash = currentDraft.getHash();
                } catch (Exception e) {
                    log.warn("获取 Dify 草稿失败，将尝试无 Hash 同步: {}", e.getMessage());
                }

                DifyWorkflowDraft syncDTO = new DifyWorkflowDraft();
                Map<String, Object> difyGraph = difyWorkflowConverter.convertToDifyDSL(targetGraph);
                syncDTO.setGraph(difyGraph);
                syncDTO.setFeatures(new HashMap<>());
                if (currentHash != null) syncDTO.setHash(currentHash);
                difyWorkflowClient.syncWorkflowDraft(difyAppId, syncDTO);

            } catch (Exception e) {
                throw new BusinessException("sync_failed_before_run", "同步失败: " + e.getMessage());
            }

            // ... (执行) ...
            Instant startTime = Instant.now();
            DifyWorkflowRunResponse runResult = null;
            String runId = null;
            String status = "FAILED";
            Map<String, Object> outputs = null;
            String errorMsg = null;

            try {
                log.info("调用 Dify 执行工作流...");
                DifyWorkflowRunRequest request = new DifyWorkflowRunRequest();
                request.setInputs(runDTO.getInputs());
                request.setResponseMode("blocking");
                request.setUser(userId.toString());

                runResult = difyWorkflowClient.runWorkflowDraft(difyAppId, request);

                if (runResult != null) {
                    runId = runResult.getWorkflowRunId();
                    if (runId == null) runId = runResult.getId();
                    status = runResult.getStatus() != null ? runResult.getStatus().toUpperCase() : "UNKNOWN";
                    outputs = runResult.getOutputs();
                    if ("SUCCEEDED".equalsIgnoreCase(status)) status = "SUCCEEDED";
                    if (runResult.getError() != null) errorMsg = runResult.getError();
                } else {
                    errorMsg = "Dify 返回了空结果";
                }
            } catch (Exception e) {
                log.error("Dify 执行异常", e);
                status = "FAILED";
                errorMsg = e.getMessage();
                if (e instanceof feign.FeignException) {
                    errorMsg += " | " + ((feign.FeignException) e).contentUTF8();
                }
            }

            Instant endTime = Instant.now();
            long durationMs = Duration.between(startTime, endTime).toMillis();

            // ... (Trace) ...
            ExecutionTraceDTO trace = new ExecutionTraceDTO();
            trace.setId(UUID.randomUUID());
            trace.setUserId(userId);
            trace.setTaskId(taskId);
            trace.setWorkflowId(studentWorkflow.getId());
            trace.setRunId(runId);
            trace.setExecutionMode("EXPERIMENT");
            trace.setStatus(status);
            trace.setDurationMs(durationMs);
            try {
                if (runDTO.getInputs() != null) trace.setInputs(objectMapper.valueToTree(runDTO.getInputs()));
                if (outputs != null) trace.setOutputs(objectMapper.valueToTree(outputs));
            } catch (Exception e) {
                log.warn("序列化审计数据失败(不影响主流程): {}", e.getMessage());
            }

            executionClient.saveTrace(trace);
            studentWorkflow.setLastRunId(trace.getId().toString());
            updateById(studentWorkflow);

            if ("FAILED".equalsIgnoreCase(status)) {
                throw new BusinessException("workflow_execution_failed", errorMsg != null ? errorMsg : "工作流执行失败");
            }

            // 转换 ExecutionTraceDTO -> StudentWorkflowRunDTO
            return toRunDTO(trace);
        } finally {
            releaseRunLock(runLockKey);
        }
    }

    @Override
    public StudentWorkflowRunDTO getExecutionResult(UUID id) {
        StudentWorkflow workflow = getById(id);
        if (workflow == null) {
            throw new BusinessException("workflow_not_found", "未找到学生工作流: " + id);
        }

        String lastRunId = workflow.getLastRunId();
        if (lastRunId == null) {
            throw new BusinessException("no_execution_record", "未找到该学生工作流的执行记录");
        }

        UUID traceId = UUID.fromString(lastRunId);
        ExecutionTraceDTO trace = executionClient.getTrace(traceId);
        return toRunDTO(trace);
    }

    @Override
    public boolean deleteStudentWorkflow(UUID id) {
        log.info("删除学生工作流: id={}", id);
        return removeById(id);
    }

    @Override
    public Flux<ServerSentEvent<String>> executeStudentWorkflowStream(StudentWorkflowRunDTO runDTO) {
        UUID userId = runDTO.getUserId();
        UUID taskId = runDTO.getTaskId();
        
        log.info("执行学生工作流(实验模式/流式): userId={}, taskId={}", userId, taskId);

        String runLockKey = RUN_LOCK_KEY_PREFIX + userId;
        if (!tryAcquireRunLock(runLockKey)) {
            return Flux.error(new BusinessException("workflow_running", "用户正在执行其他工作流，无法重复执行"));
        }

        // 1. 获取Task信息（用于校验与展示）
        TaskDTO task = taskClient.getTaskById(taskId);
        if (task == null) {
            releaseRunLock(runLockKey);
            throw new BusinessException("task_not_found", "未找到任务: " + taskId);
        }

        // 2. 确保学生拥有专属 Dify App（实验模式下使用学生自己的 App）
        UserDTO user = userClient.ensureDifyApp(userId);
        String difyAppId = user != null ? user.getDifyAppId() : null;
        if (difyAppId == null || difyAppId.isBlank()) {
            releaseRunLock(runLockKey);
            throw new BusinessException("dify_app_not_bound", "学生未绑定 Dify App，且自动创建失败");
        }

        // 校验图数据合法性
        try {
            taskConfigValidator.validate(task, runDTO.getGraph());
        } catch (BusinessException e) {
            releaseRunLock(runLockKey);
            throw e;
        }

        // 3. 获取或创建 StudentWorkflow 并更新 graphData
        QueryWrapper<StudentWorkflow> queryWrapper = new QueryWrapper<>();
        queryWrapper.eq("user_id", userId).eq("task_id", taskId).eq("deleted", 0);
        StudentWorkflow studentWorkflow = getOne(queryWrapper);
        if (studentWorkflow == null) {
            studentWorkflow = new StudentWorkflow();
            studentWorkflow.setUserId(userId);
            studentWorkflow.setTaskId(taskId);
            studentWorkflow.setName("学生工作流");
            studentWorkflow.setDeleted(0);
            save(studentWorkflow);
        }
        
        try {
            studentWorkflow.setGraphData(objectMapper.writeValueAsString(runDTO.getGraph()));
        } catch (Exception e) {
            log.error("序列化图数据时出错", e);
        }
        updateById(studentWorkflow);

        final StudentWorkflow finalStudentWorkflow = studentWorkflow;

        // 4. 执行前同步草稿到 Dify (Sync-Before-Run)
        try {
            String currentHash = null;
            try {
                DifyWorkflowDraft currentDraft = difyWorkflowClient.getWorkflowDraft(difyAppId);
                if (currentDraft != null) {
                    currentHash = currentDraft.getHash();
                }
            } catch (Exception e) {
                log.warn("获取 Dify 草稿失败，将尝试无 Hash 同步: {}", e.getMessage());
            }

            DifyWorkflowDraft syncDTO = new DifyWorkflowDraft();
            Map<String, Object> difyGraph = difyWorkflowConverter.convertToDifyDSL(runDTO.getGraph());
            syncDTO.setGraph(difyGraph);
            syncDTO.setFeatures(new HashMap<>()); // 如果有 features 配置可在此处添加
            if (currentHash != null) {
                syncDTO.setHash(currentHash);
            }

            difyWorkflowClient.syncWorkflowDraft(difyAppId, syncDTO);
            log.info("执行前草稿同步成功: appId={}", difyAppId);
        } catch (Exception e) {
            log.error("执行前同步失败", e);
            releaseRunLock(runLockKey);
            throw new BusinessException("sync_failed_before_run", "同步 Dify 失败: " + e.getMessage());
        }

        // 5. 准备审计数据容器
        AtomicReference<StringBuilder> fullTextBuilder = new AtomicReference<>(new StringBuilder());
        AtomicReference<String> runIdRef = new AtomicReference<>(null);
        AtomicReference<String> statusRef = new AtomicReference<>("FAILED"); 
        AtomicReference<Map<String, Object>> outputsRef = new AtomicReference<>(null);
        AtomicReference<Long> startTimeRef = new AtomicReference<>(System.currentTimeMillis());

        // 6. 调用 Dify 流式接口
        DifyWorkflowRunRequest request = new DifyWorkflowRunRequest();
        request.setInputs(runDTO.getInputs());
        request.setResponseMode("streaming");
        request.setUser(userId.toString());

        return difyWorkflowClient.runWorkflowDraftFlux(difyAppId, request)
            .doFinally(signalType -> releaseRunLock(runLockKey)) // 无论成功失败均释放锁
            .doOnNext(sse -> {
                String jsonStr = sse.data();
                if (jsonStr == null) return;

                try {
                    JsonNode rootNode = objectMapper.readTree(jsonStr);
                    String event = rootNode.path("event").asText();
                    JsonNode dataNode = rootNode.path("data");

                    if ("workflow_started".equals(event)) {
                        if (dataNode.has("id")) runIdRef.set(dataNode.get("id").asText());
                        log.info("工作流开始执行 RunID={}", runIdRef.get());
                    } else if ("node_started".equals(event)) {
                        String title = dataNode.path("title").asText();
                        log.info("节点开始执行: {}", title);
                        fullTextBuilder.set(new StringBuilder()); // 节点切换时重置文本积累
                    } else if ("text_chunk".equals(event)) {
                        String text = dataNode.path("text").asText();
                        fullTextBuilder.get().append(text);
                    } else if ("workflow_finished".equals(event)) {
                        if (dataNode.has("id")) runIdRef.set(dataNode.get("id").asText());
                        if (dataNode.has("status")) statusRef.set(dataNode.get("status").asText().toUpperCase());
                        if (dataNode.has("outputs")) {
                            Map<String, Object> outputs = objectMapper.convertValue(dataNode.get("outputs"), Map.class);
                            outputsRef.set(outputs);
                        }
                        log.info("工作流执行完成, Status={}", statusRef.get());
                    } else if ("error".equals(event)) {
                        log.error("工作流执行中 Dify 返回错误: {}", dataNode);
                    }
                } catch (Exception e) {
                    log.warn("审计解析 SSE 数据失败: {}", e.getMessage());
                }
            })
            .doOnComplete(() -> {
                // 流结束时异步保存轨迹
                long duration = System.currentTimeMillis() - startTimeRef.get();
                
                ExecutionTraceDTO trace = new ExecutionTraceDTO();
                trace.setId(UUID.randomUUID());
                trace.setUserId(userId);
                trace.setTaskId(taskId);
                trace.setWorkflowId(finalStudentWorkflow.getId());
                trace.setRunId(runIdRef.get());
                trace.setExecutionMode("EXPERIMENT");
                trace.setStatus(statusRef.get());
                trace.setDurationMs(duration);

                try {
                    if (runDTO.getInputs() != null) trace.setInputs(objectMapper.valueToTree(runDTO.getInputs()));
                    if (outputsRef.get() != null) {
                        trace.setOutputs(objectMapper.valueToTree(outputsRef.get()));
                    } else {
                        Map<String, String> simpleOutput = new HashMap<>();
                        simpleOutput.put("text", fullTextBuilder.get().toString());
                        trace.setOutputs(objectMapper.valueToTree(simpleOutput));
                    }
                } catch (Exception e) {
                    log.error("审计记录序列化失败", e);
                }

                // 使用 BoundedElastic 调度器执行数据库 IO
                Mono.fromRunnable(() -> {
                    try {
                        executionClient.saveTrace(trace);
                        finalStudentWorkflow.setLastRunId(trace.getId().toString());
                        updateById(finalStudentWorkflow);
                    } catch (Exception e) {
                        log.error("保存审计记录到数据库失败", e);
                    }
                }).subscribeOn(Schedulers.boundedElastic()).subscribe();
            })
            .doOnError(e -> log.error("流式执行发生异常", e));
    }

    private void ensureStepsCompleted(UUID userId, UUID taskId, TaskDTO task) {
        if (task == null || task.getStandardStepProtocol() == null) return;

        int requiredSteps = 0;
        try {
            Object protocolRaw = task.getStandardStepProtocol();
            Map<?, ?> protocol = protocolRaw instanceof Map<?, ?> m ? m : objectMapper.convertValue(protocolRaw, Map.class);
            Object stepsObj = protocol.get("steps");
            if (stepsObj instanceof List<?> list) {
                requiredSteps = list.size();
            }
        } catch (Exception e) {
            // 协议解析失败不阻断实验模式执行
            return;
        }
        if (requiredSteps <= 0) return;

        StudentWorkflow studentWorkflow = getOne(new QueryWrapper<StudentWorkflow>()
                .eq("user_id", userId).eq("task_id", taskId).eq("deleted", 0));
        
        if (studentWorkflow == null) {
            throw new BusinessException("workflow_not_found", "未找到学生工作流进度记录");
        }
        
        if (studentWorkflow.getCompletedSteps() == null) {
            throw new BusinessException("steps_not_completed", "要求先完成标准步骤协议的引导");
        }

        try {
            List<?> completed = objectMapper.readValue(studentWorkflow.getCompletedSteps(), List.class);
            if (completed == null || completed.size() < requiredSteps) {
                throw new BusinessException("steps_not_completed", "要求先完成标准步骤协议的所有步骤引导");
            }
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessException("steps_parse_error", "步骤完成状态解析失败");
        }
    }

    private StudentWorkflowDTO convertToDTO(StudentWorkflow entity) {
        if (entity == null) return null;
        StudentWorkflowDTO dto = new StudentWorkflowDTO();
        dto.setId(entity.getId());
        dto.setUserId(entity.getUserId());
        dto.setTaskId(entity.getTaskId());
        dto.setName(entity.getName());
        dto.setHash(entity.getHash());
        dto.setLastRunId(entity.getLastRunId());
        dto.setStatus(entity.getStatus());
        dto.setCreatedAt(entity.getCreatedAt());
        dto.setUpdatedAt(entity.getUpdatedAt());

        try {
            if (entity.getGraphData() != null) {
                dto.setGraphData(objectMapper.readValue(entity.getGraphData(), Map.class));
            }
            if (entity.getCompletedSteps() != null) {
                dto.setCompletedSteps(objectMapper.readValue(entity.getCompletedSteps(), List.class));
            }
        } catch (Exception e) {
            log.error("实体转换 DTO 过程中解析 JSON 失败", e);
        }
        return dto;
    }

    private StudentWorkflowRunDTO toRunDTO(ExecutionTraceDTO trace) {
        if (trace == null) return null;
        StudentWorkflowRunDTO dto = new StudentWorkflowRunDTO();
        dto.setTraceId(trace.getId() != null ? trace.getId().toString() : null);
        dto.setRunId(trace.getRunId());
        dto.setStatus(trace.getStatus());
        dto.setDurationMs(trace.getDurationMs());
        dto.setInputs(trace.getInputs());
        dto.setOutputs(trace.getOutputs());
        dto.setUserId(trace.getUserId());
        dto.setTaskId(trace.getTaskId());
        return dto;
    }

    private boolean tryAcquireRunLock(String lockKey) {
        Boolean locked = stringRedisTemplate.opsForValue().setIfAbsent(lockKey, "1", RUN_LOCK_TTL);
        return Boolean.TRUE.equals(locked);
    }

    private void releaseRunLock(String lockKey) {
        try {
            stringRedisTemplate.delete(lockKey);
        } catch (Exception e) {
            log.warn("释放运行锁失败 (不影响主流程): {}", e.getMessage());
        }
    }
}
