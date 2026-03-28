package com.agent.training.lab.freemode.service.impl;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.workflow.stream.WorkflowStreamAuditContext;
import com.agent.training.common.workflow.stream.WorkflowStreamEventParser;
import com.agent.training.execution.client.ExecutionClient;
import com.agent.training.execution.dto.ExecutionTraceDTO;
import com.agent.training.execution.stream.WorkflowStreamTraceBuilder;
import com.agent.training.lab.common.lock.WorkflowRunLockManager;
import com.agent.training.lab.freemode.service.FreeModeWorkflowService;
import com.agent.training.lab.workflow.entity.StudentWorkflow;
import com.agent.training.lab.workflow.mapper.StudentWorkflowMapper;
import com.agent.training.lab.workflow.service.validation.TaskConfigValidator;
import com.agent.training.task.client.TaskClient;
import com.agent.training.task.dto.TaskDTO;
import com.agent.training.workflow.dto.StudentWorkflowRunDTO;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.dify.infra.app.training.client.DifyTrainingClient;
import com.dify.infra.app.training.dto.TrainingWorkflowBlockingResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * 自由实验模式 — 直接调用 Dify 内部引擎执行学生编排的工作流。
 * <p>
 * 不需要 Dify App / Draft / Publish / API Key。
 * 学生在 Vue 画布上编排什么，就直接执行什么。
 */
@Service
@Slf4j
public class FreeModeWorkflowServiceImpl implements FreeModeWorkflowService {

    @Autowired
    private StudentWorkflowMapper studentWorkflowMapper;
    @Autowired
    private DifyTrainingClient difyTrainingClient;
    @Autowired
    private ExecutionClient executionClient;
    @Autowired
    private TaskClient taskClient;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private TaskConfigValidator taskConfigValidator;
    @Autowired
    private WorkflowRunLockManager workflowRunLockManager;

    @Override
    public Flux<ServerSentEvent<String>> executeStream(StudentWorkflowRunDTO runDTO) {
        UUID userId = runDTO.getUserId();
        UUID taskId = runDTO.getTaskId();
        Map<String, Object> graph = runDTO.getGraph();

        log.info("自由实验(流式): userId={}, taskId={}", userId, taskId);

        TaskDTO task = validateAndGetTask(taskId, graph);

        String runLockKey = workflowRunLockManager.lockKeyForUser(userId.toString());
        WorkflowRunLockManager.LockHandle lockHandle = workflowRunLockManager.tryAcquire(runLockKey);
        if (lockHandle == null) {
            return Flux.error(new BusinessException("workflow_running", "该学生已有正在运行的实验，请稍后重试"));
        }

        StudentWorkflow studentWorkflow = saveGraphData(userId, taskId, graph);
        final StudentWorkflow finalWorkflow = studentWorkflow;

        WorkflowStreamAuditContext ctx = new WorkflowStreamAuditContext(true);
        WorkflowStreamEventParser parser = new WorkflowStreamEventParser(objectMapper);

        return difyTrainingClient.executeStream(graph, asMap(runDTO.getInputs()), userId.toString())
                .doFinally(signalType -> workflowRunLockManager.release(lockHandle))
                .doOnNext(sse -> {
                    String jsonStr = sse.data();
                    if (jsonStr == null) return;
                    try {
                        JsonNode root = objectMapper.readTree(jsonStr);
                        String event = root.has("event") ? root.path("event").asText() : null;
                        parser.parseEvent(event, root, ctx);
                    } catch (Exception e) {
                        log.warn("审计解析 SSE 失败: {}", e.getMessage());
                    }
                })
                .doOnComplete(() -> {
                    var trace = WorkflowStreamTraceBuilder.buildTrace(
                            ctx, userId, taskId, runDTO.getInputs(),
                            "EXPERIMENT", finalWorkflow.getId(), objectMapper, null);
                    Mono.fromRunnable(() -> {
                        try {
                            executionClient.saveTrace(trace);
                            finalWorkflow.setLastRunId(trace.getId().toString());
                            studentWorkflowMapper.updateById(finalWorkflow);
                        } catch (Exception e) {
                            log.error("保存审计记录失败", e);
                        }
                    }).subscribeOn(Schedulers.boundedElastic()).subscribe();
                })
                .doOnError(e -> {
                    log.error("自由实验流式执行异常", e);
                    workflowRunLockManager.release(lockHandle);
                });
    }

    @Override
    public StudentWorkflowRunDTO executeBlocking(StudentWorkflowRunDTO runDTO) {
        UUID userId = runDTO.getUserId();
        UUID taskId = runDTO.getTaskId();
        Map<String, Object> graph = runDTO.getGraph();

        log.info("自由实验(阻塞): userId={}, taskId={}", userId, taskId);

        TaskDTO task = validateAndGetTask(taskId, graph);

        String runLockKey = workflowRunLockManager.lockKeyForUser(userId.toString());
        WorkflowRunLockManager.LockHandle lockHandle = workflowRunLockManager.tryAcquire(runLockKey);
        if (lockHandle == null) {
            throw new BusinessException("workflow_running", "该学生已有正在运行的实验，请稍后重试");
        }

        try {
            StudentWorkflow studentWorkflow = saveGraphData(userId, taskId, graph);

            Instant startTime = Instant.now();
            TrainingWorkflowBlockingResponse result = difyTrainingClient.executeBlockingResult(
                    graph, asMap(runDTO.getInputs()), userId.toString());
            Instant endTime = Instant.now();
            long durationMs = Duration.between(startTime, endTime).toMillis();

            String status = result != null ? result.getStatus() : "FAILED";
            Map<String, Object> outputs = result != null ? result.getOutputs() : null;
            String errorMsg = result != null ? result.getError() : "Training API 返回空结果";

            ExecutionTraceDTO trace = new ExecutionTraceDTO();
            trace.setId(UUID.randomUUID());
            trace.setUserId(userId);
            trace.setTaskId(taskId);
            trace.setWorkflowId(studentWorkflow.getId());
            trace.setExecutionMode("EXPERIMENT");
            trace.setStatus(status.toUpperCase());
            trace.setDurationMs(durationMs);
            try {
                if (runDTO.getInputs() != null) trace.setInputs(objectMapper.valueToTree(runDTO.getInputs()));
                if (outputs != null) trace.setOutputs(objectMapper.valueToTree(outputs));
            } catch (Exception e) {
                log.warn("序列化审计数据失败: {}", e.getMessage());
            }

            executionClient.saveTrace(trace);
            studentWorkflow.setLastRunId(trace.getId().toString());
            studentWorkflowMapper.updateById(studentWorkflow);

            if ("FAILED".equalsIgnoreCase(status)) {
                throw new BusinessException("workflow_execution_failed",
                        errorMsg != null ? errorMsg : "工作流执行失败");
            }

            StudentWorkflowRunDTO resultDTO = new StudentWorkflowRunDTO();
            resultDTO.setUserId(userId);
            resultDTO.setTaskId(taskId);
            resultDTO.setTraceId(trace.getId().toString());
            resultDTO.setStatus(status);
            resultDTO.setDurationMs(durationMs);
            resultDTO.setOutputs(outputs);
            return resultDTO;
        } finally {
            workflowRunLockManager.release(lockHandle);
        }
    }

    private TaskDTO validateAndGetTask(UUID taskId, Map<String, Object> graph) {
        if (taskId == null) throw new BusinessException("bad_request", "taskId 不能为空");
        if (graph == null || graph.isEmpty()) throw new BusinessException("bad_request", "graph 不能为空");

        TaskDTO task = taskClient.getTaskById(taskId);
        if (task == null) throw new BusinessException("task_not_found", "未找到任务: " + taskId);

        taskConfigValidator.validate(task, graph);
        return task;
    }

    private StudentWorkflow saveGraphData(UUID userId, UUID taskId, Map<String, Object> graph) {
        QueryWrapper<StudentWorkflow> qw = new QueryWrapper<>();
        qw.eq("user_id", userId).eq("task_id", taskId).eq("deleted", 0);
        StudentWorkflow workflow = studentWorkflowMapper.selectOne(qw);

        if (workflow == null) {
            workflow = new StudentWorkflow();
            workflow.setId(UUID.randomUUID());
            workflow.setUserId(userId);
            workflow.setTaskId(taskId);
            workflow.setName("学生工作流");
            workflow.setDeleted(0);
            studentWorkflowMapper.insert(workflow);
        }

        try {
            workflow.setGraphData(objectMapper.writeValueAsString(graph));
        } catch (Exception e) {
            log.error("序列化图数据出错", e);
        }
        studentWorkflowMapper.updateById(workflow);
        return workflow;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> asMap(Object inputs) {
        if (inputs == null) return Map.of();
        if (inputs instanceof Map) return (Map<String, Object>) inputs;
        return objectMapper.convertValue(inputs, Map.class);
    }
}
