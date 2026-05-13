package com.agent.training.lab.common.console;

import com.agent.training.common.workflow.stream.ChatStreamAuditContext;
import com.agent.training.common.workflow.stream.ChatWorkflowStreamEventParser;
import com.agent.training.common.workflow.stream.WorkflowStreamAuditContext;
import com.agent.training.common.workflow.stream.WorkflowStreamEventParser;
import com.agent.training.lab.common.timeout.RunningWorkflowRegistry;
import com.agent.training.lab.pool.entity.WorkflowAppPool;
import com.agent.training.execution.client.ExecutionClient;
import com.agent.training.execution.dto.ExecutionTraceDTO;
import com.agent.training.execution.stream.WorkflowStreamTraceBuilder;
import com.agent.training.lab.common.progress.service.StudentTaskProgressService;
import com.dify.infra.console.client.DifyWorkflowClient;
import com.dify.infra.console.request.DifyWorkflowRunRequest;
import com.dify.infra.console.response.DifyWorkflowRunResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import reactor.core.publisher.SignalType;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 统一 Console 执行：同步草稿 + 流式/阻塞 run + 释放资源 + 写 trace、更新 lastRunId。
 * 标准模式与实验台共用，不关心步骤协议，只负责「用这份图 + inputs 跑一次」。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LabWorkflowExecutionService {

    private final ConsoleDraftSyncService consoleDraftSyncService;
    private final DifyWorkflowClient difyWorkflowClient;
    private final ExecutionClient executionClient;
    private final StudentTaskProgressService progressService;
    private final ObjectMapper objectMapper;
    private final RunningWorkflowRegistry runningWorkflowRegistry;

    /**
     * 流式执行：先同步草稿，再 runWorkflowDraftFlux，结束时释放资源并落库 trace、更新 lastRunId。
     * @param initialConversationId 聊天工作流时可选传入请求中的 conversation_id，以便首轮未从流中带回时仍能落库
     */
    public Flux<ServerSentEvent<String>> runStream(
            String difyAppId,
            String appMode,
            Map<String, Object> graph,
            DifyWorkflowRunRequest request,
            UUID userId,
            UUID taskId,
            UUID progressId,
            Object inputsForTrace,
            Runnable onFinally,
            String initialConversationId,
            String executionMode) {
        consoleDraftSyncService.syncDraft(difyAppId, graph, appMode);

        boolean isChat = WorkflowAppPool.APP_MODE_ADVANCED_CHAT.equals(appMode);
        if (isChat) {
            ChatStreamAuditContext ctx = new ChatStreamAuditContext();
            if (initialConversationId != null && !initialConversationId.isBlank()) ctx.getConversationId().set(initialConversationId);
            ChatWorkflowStreamEventParser chatParser = new ChatWorkflowStreamEventParser(objectMapper);
            AtomicBoolean tracePersisted = new AtomicBoolean(false);
            return difyWorkflowClient.runWorkflowDraftFlux(difyAppId, request, appMode)
                    .doOnNext(sse -> {
                        parseAndCollectChat(sse, chatParser, ctx);
                        tryUpdateRunningWorkflowDifyTaskId(sse, userId);
                    })
                    .doOnComplete(() -> persistTraceAndLastRunId(ctx, userId, taskId, progressId, inputsForTrace, executionMode, null, tracePersisted))
                    .doFinally(signalType -> {
                        persistTraceForTerminalSignal(ctx, userId, taskId, progressId, inputsForTrace, executionMode, signalType, tracePersisted);
                        if (onFinally != null) onFinally.run();
                    });
        }
        WorkflowStreamAuditContext ctx = new WorkflowStreamAuditContext(true);
        WorkflowStreamEventParser parser = new WorkflowStreamEventParser(objectMapper);
        AtomicBoolean tracePersisted = new AtomicBoolean(false);
        return difyWorkflowClient.runWorkflowDraftFlux(difyAppId, request, appMode)
                .doOnNext(sse -> {
                    parseAndCollectWorkflow(sse, parser, ctx);
                    tryUpdateRunningWorkflowDifyTaskId(sse, userId);
                })
                .doOnComplete(() -> persistTraceAndLastRunId(ctx, userId, taskId, progressId, inputsForTrace, executionMode, null, tracePersisted))
                .doFinally(signalType -> {
                    persistTraceForTerminalSignal(ctx, userId, taskId, progressId, inputsForTrace, executionMode, signalType, tracePersisted);
                    if (onFinally != null) onFinally.run();
                });
    }

    /**
     * 阻塞执行：同步草稿 → runWorkflowDraft → 落库 trace、更新 lastRunId，返回结果；调用方负责 finally 释放。
     */
    public DifyWorkflowRunResponse runBlocking(
            String difyAppId,
            String appMode,
            Map<String, Object> graph,
            DifyWorkflowRunRequest request,
            UUID userId,
            UUID taskId,
            UUID progressId,
            Object inputsForTrace,
            String executionMode) {
        consoleDraftSyncService.syncDraft(difyAppId, graph, appMode);
        DifyWorkflowRunResponse res = difyWorkflowClient.runWorkflowDraft(difyAppId, request);
        if (res != null && progressId != null) {
            String conversationId = request != null && request.getConversationId() != null && !request.getConversationId().isBlank() ? request.getConversationId() : null;
            ExecutionTraceDTO trace = traceFromBlockingResponse(res, userId, taskId, inputsForTrace, conversationId, executionMode);
            trace.setWorkflowId(progressId);
            executionClient.saveTrace(trace);
            progressService.updateLastRunId(progressId, trace.getId().toString());
        }
        return res;
    }

    /** 普通工作流：委托 {@link WorkflowStreamEventParser}。tts_message / tts_message_end 无 data 子对象时用根作为 payload。 */
    private void tryUpdateRunningWorkflowDifyTaskId(ServerSentEvent<String> sse, UUID userId) {
        if (sse == null || sse.data() == null || userId == null || runningWorkflowRegistry == null) return;
        try {
            JsonNode root = objectMapper.readTree(sse.data());
            String taskIdStr = null;
            if (root.has("task_id") && root.get("task_id").isTextual()) {
                taskIdStr = root.get("task_id").asText();
            } else if (root.has("data") && root.get("data").isObject() && root.get("data").has("task_id")) {
                taskIdStr = root.get("data").get("task_id").asText(null);
            }
            if (taskIdStr != null && !taskIdStr.isBlank()) {
                runningWorkflowRegistry.updateDifyTaskId(userId, taskIdStr);
            }
        } catch (Exception e) {
            // ignore
        }
    }

    private void parseAndCollectWorkflow(ServerSentEvent<String> sse, WorkflowStreamEventParser parser, WorkflowStreamAuditContext ctx) {
        String json = sse.data();
        if (json == null) return;
        try {
            JsonNode root = objectMapper.readTree(json);
            String event = root.has("event") ? root.path("event").asText() : null;
            JsonNode data = root.path("data");
            if (!data.isObject() && ("tts_message".equals(event) || "tts_message_end".equals(event) || "error".equals(event)))
                data = root;
            parser.parseEvent(event, data.isObject() ? data : null, ctx);
        } catch (Exception e) {
            log.warn("解析工作流 SSE 失败: {}", e.getMessage());
        }
    }

    /** 聊天工作流：解析整条 payload，支持 message / message_end；conversation_id 从根补取。 */
    private void parseAndCollectChat(ServerSentEvent<String> sse, ChatWorkflowStreamEventParser chatParser, WorkflowStreamAuditContext ctx) {
        String json = sse.data();
        if (json == null) return;
        try {
            JsonNode root = objectMapper.readTree(json);
            String event = root.has("event") ? root.path("event").asText() : null;
            chatParser.parseEvent(event, root, ctx);
            if (root.has("conversation_id")) {
                String cid = root.path("conversation_id").asText(null);
                if (cid != null && !cid.isBlank()) ctx.getConversationId().set(cid);
            }
        } catch (Exception e) {
            log.warn("解析聊天工作流 SSE 失败: {}", e.getMessage());
        }
    }

    private void persistTraceForTerminalSignal(WorkflowStreamAuditContext ctx, UUID userId, UUID taskId, UUID progressId,
                                               Object inputsForTrace, String executionMode, SignalType signalType,
                                               AtomicBoolean tracePersisted) {
        if (signalType == SignalType.ON_COMPLETE) {
            return;
        }
        String status = signalType == SignalType.CANCEL ? "CANCELLED" : "FAILED";
        persistTraceAndLastRunId(ctx, userId, taskId, progressId, inputsForTrace, executionMode, status, tracePersisted);
    }

    private void persistTraceAndLastRunId(WorkflowStreamAuditContext ctx, UUID userId, UUID taskId, UUID progressId,
                                          Object inputsForTrace, String executionMode, String statusOverride,
                                          AtomicBoolean tracePersisted) {
        if (tracePersisted != null && !tracePersisted.compareAndSet(false, true)) {
            return;
        }
        String conversationId = (ctx.getConversationId() != null && ctx.getConversationId().get() != null) ? ctx.getConversationId().get() : null;
        ExecutionTraceDTO trace = WorkflowStreamTraceBuilder.buildTrace(
                ctx, userId, taskId, inputsForTrace, executionMode, progressId, objectMapper, conversationId);
        if (statusOverride != null && !statusOverride.isBlank()) {
            trace.setStatus(statusOverride);
        }
        Mono.fromRunnable(() -> {
            try {
                executionClient.saveTrace(trace);
                if (progressId != null) progressService.updateLastRunId(progressId, trace.getId().toString());
            } catch (Exception e) {
                log.error("保存审计/更新 lastRunId 失败", e);
            }
        }).subscribeOn(Schedulers.boundedElastic()).subscribe();
    }

    private ExecutionTraceDTO traceFromBlockingResponse(DifyWorkflowRunResponse res, UUID userId, UUID taskId, Object inputs, String conversationId, String executionMode) {
        ExecutionTraceDTO trace = new ExecutionTraceDTO();
        trace.setId(UUID.randomUUID());
        trace.setUserId(userId);
        trace.setTaskId(taskId);
        trace.setRunId(res.getWorkflowRunId() != null ? res.getWorkflowRunId() : res.getId());
        trace.setExecutionMode(executionMode);
        trace.setStatus(res.getStatus() != null ? res.getStatus().toUpperCase() : "UNKNOWN");
        trace.setDurationMs(0L);
        if (conversationId != null && !conversationId.isBlank()) trace.setConversationId(conversationId);
        try {
            if (inputs != null) trace.setInputs(objectMapper.valueToTree(inputs));
            if (res.getOutputs() != null) trace.setOutputs(objectMapper.valueToTree(res.getOutputs()));
        } catch (Exception e) {
            log.warn("序列化 trace 输入/输出失败: {}", e.getMessage());
        }
        return trace;
    }
}
