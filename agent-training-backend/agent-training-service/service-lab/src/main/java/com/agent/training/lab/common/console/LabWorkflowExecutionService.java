package com.agent.training.lab.common.console;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.workflow.stream.ChatStreamAuditContext;
import com.agent.training.common.workflow.stream.ChatWorkflowStreamEventParser;
import com.agent.training.common.workflow.stream.WorkflowStreamAuditContext;
import com.agent.training.common.workflow.stream.WorkflowStreamEventParser;
import com.agent.training.execution.dto.ExecutionTraceDTO;
import com.agent.training.execution.stream.WorkflowStreamTraceBuilder;
import com.agent.training.lab.common.runtime.GraphSnapshotRunClient;
import com.agent.training.lab.common.runtime.WorkflowRun;
import com.agent.training.lab.common.runtime.WorkflowRunAuditPublisher;
import com.agent.training.lab.common.runtime.WorkflowRunStore;
import com.agent.training.lab.common.runtime.WorkflowRunStopService;
import com.agent.training.lab.common.runtime.WorkflowRunQueueStream;
import com.dify.infra.console.request.DifyWorkflowRunRequest;
import com.dify.infra.console.response.DifyWorkflowRunResponse;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.util.Map;
import java.util.UUID;

/** Dify 运行事件的转发、终态持久化和已受理请求的结果重读。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LabWorkflowExecutionService {

    private final WorkflowRunStore store;
    private final WorkflowRunAuditPublisher publisher;
    private final ObjectMapper mapper;
    private final GraphSnapshotRunClient snapshotRunClient;
    private final WorkflowRunStopService stopService;
    private final WorkflowRunQueueStream queueStream;

    public boolean isRunning(UUID userId) {
        return (queueStream!=null && queueStream.hasPending(userId)) || snapshotRunClient.isRunning(userId);
    }

    public Flux<ServerSentEvent<String>> runStream(WorkflowRun.Admission admission, String appMode,
                                                   Map<String, Object> graph, DifyWorkflowRunRequest request,
                                                   Object inputsForTrace) {
        WorkflowRun run = admission.run();
        if (run.status()==WorkflowRun.Status.QUEUED || run.status()==WorkflowRun.Status.CLAIMED) {
            return queueStream.observe(run);
        }
        if (!admission.created()) {
            return replayStream(run);
        }
        return runClaimedStream(run,appMode,graph,request,inputsForTrace,null);
    }

    /** 队列仅对明确未启动的容量拒绝重排；传输失败仍使用原来的 UNKNOWN 语义。 */
    public Flux<ServerSentEvent<String>> runClaimedStream(WorkflowRun run,String appMode,
            Map<String,Object> graph,DifyWorkflowRunRequest request,Object inputsForTrace,Runnable capacityRejected) {
        return Flux.usingWhen(
                Mono.fromSupplier(() -> new RunAudit(run, appMode, request, inputsForTrace,capacityRejected)),
                audit -> Flux.concat(Mono.just(receipt(run)), Flux.defer(() ->
                                snapshotRunClient.stream(graph, appMode, request, run.userId(), run.taskId(), run.id()))
                        // Dify I/O 线程不执行 JDBC。终态在转发给浏览器之前提交到 PostgreSQL。
                        .publishOn(Schedulers.boundedElastic(), 1)
                        .doOnNext(audit::observe)
                        .filter(event -> !audit.deferred)
                        .concatWith(Flux.defer(() -> audit.terminalStored || audit.deferred
                                ? Flux.empty() : Flux.error(resultUnknown())))),
                this::finishAudit,
                (audit, error) -> finishAudit(audit),
                this::finishAudit)
                .onErrorMap(DataAccessException.class,
                        error -> new BusinessException("run_record_unavailable", "运行记录暂不可用，请使用原请求 ID 查询结果"))
                // 有界预取，浏览器离开后保持原上游观察至终态/绝对超时，不重新执行图。
                .publish(32).autoConnect(1)
                .doOnCancel(() -> Mono.fromRunnable(() -> stopService.onDisconnect(run))
                        .subscribeOn(Schedulers.boundedElastic())
                        .subscribe(ignored -> { }, error -> log.warn("断流停止待核对 runId={}", run.id())));
    }

    public Flux<ServerSentEvent<String>> replayStream(WorkflowRun run) {
        if (run.terminalEvent()==null && queueStream!=null && queueStream.manages(run)) {
            return queueStream.observe(run);
        }
        if (run.terminalEvent() == null) {
            return Flux.concat(Mono.just(receipt(run)), Flux.error(incompleteRun(run)));
        }
        var terminal = ServerSentEvent.builder(run.terminalEvent());
        if ("error".equals(readEvent(run.terminalEvent()).path("event").asText())) {
            terminal.event("error");
        }
        return Flux.just(receipt(run), terminal.build());
    }

    public WorkflowRun.BlockingResult runBlocking(WorkflowRun.Admission admission, String appMode,
                                                  Map<String, Object> graph, DifyWorkflowRunRequest request,
                                                  Object inputsForTrace) {
        var result = runStream(admission, appMode, graph, request, inputsForTrace)
                .filter(event -> event.data() != null && !event.data().isBlank())
                .map(event -> readEvent(event.data()))
                .<DifyWorkflowRunResponse>handle((event, sink) -> {
                    switch (event.path("event").asText()) {
                        case "error" -> sink.error(engineError(event));
                        case "workflow_finished" -> sink.next(blockingResult(event));
                        default -> { }
                    }
                })
                .blockLast();
        if (result == null) {
            throw resultUnknown();
        }
        try {
            // 保留阻塞入口完成后立即查询轨迹的正常路径，失败仍由后台重试。
            publisher.deliverNow(admission.run().id());
        } catch (DataAccessException e) {
            log.warn("暂无法即时投递审计 runId={}", admission.run().id());
        }
        return new WorkflowRun.BlockingResult(admission.run().id(), result);
    }

    public WorkflowRun.BlockingResult replayBlocking(WorkflowRun run) {
        return runBlocking(new WorkflowRun.Admission(run, false), null, null, null, null);
    }

    private DifyWorkflowRunResponse blockingResult(JsonNode event) {
        var result = mapper.convertValue(event.path("data"), DifyWorkflowRunResponse.class);
        result.setWorkflowRunId(event.path("workflow_run_id").asText(result.getId()));
        return result;
    }

    private ServerSentEvent<String> receipt(WorkflowRun run) {
        var payload = mapper.createObjectNode().put("event", "run_receipt");
        payload.set("data", mapper.valueToTree(run.receipt()));
        return ServerSentEvent.builder(payload.toString()).event("run_receipt").build();
    }

    private Mono<Void> finishAudit(RunAudit audit) {
        return Mono.<Void>fromRunnable(audit::finish).subscribeOn(Schedulers.boundedElastic())
                .onErrorResume(error -> {
                    log.warn("无法记录工作流结束信号 runId={}, cause={}",
                            audit.run.id(), error.getClass().getSimpleName());
                    return Mono.empty();
                });
    }

    private JsonNode readEvent(String data) {
        try {
            return mapper.readTree(data);
        } catch (JsonProcessingException e) {
            throw new BusinessException("workflow_execution_failed", "图引擎返回了无效事件");
        }
    }

    private static BusinessException engineError(JsonNode event) {
        return new BusinessException(event.path("code").asText("workflow_execution_failed"),
                event.path("message").asText("图引擎执行失败"));
    }

    private static BusinessException incompleteRun(WorkflowRun run) {
        return run.status() == WorkflowRun.Status.RUNNING
                ? new BusinessException("run_in_progress", "原请求正在执行，请查询该运行单")
                : resultUnknown();
    }

    private static BusinessException resultUnknown() {
        return new BusinessException("run_result_unknown", "未收到图引擎终态，请核对原运行单");
    }

    private static WorkflowRun.Status terminalStatus(String event, JsonNode root) {
        if ("error".equals(event)) {
            return WorkflowRun.Status.FAILED;
        }
        if (!"workflow_finished".equals(event)) {
            return null;
        }
        return switch (root.path("data").path("status").asText()) {
            case "succeeded" -> WorkflowRun.Status.SUCCEEDED;
            case "failed", "partial-succeeded" -> WorkflowRun.Status.FAILED;
            case "stopped" -> WorkflowRun.Status.STOPPED;
            default -> WorkflowRun.Status.UNKNOWN;
        };
    }

    private record Terminal(WorkflowRun.Status status, String event, ExecutionTraceDTO trace) {}

    private final class RunAudit {
        private final WorkflowRun run;
        private final Object inputs;
        private final WorkflowStreamAuditContext context;
        private final WorkflowStreamEventParser workflowParser;
        private final ChatWorkflowStreamEventParser chatParser;
        private volatile Terminal terminal;
        private volatile boolean terminalStored;
        private volatile boolean deferred;
        private final Runnable capacityRejected;

        private RunAudit(WorkflowRun run, String appMode, DifyWorkflowRunRequest request, Object inputs,Runnable capacityRejected) {
            this.run = run;
            this.inputs = inputs;
            this.capacityRejected=capacityRejected;
            if (GraphSnapshotRunClient.APP_MODE_ADVANCED_CHAT.equals(appMode)) {
                context = new ChatStreamAuditContext();
                if (request != null) {
                    context.getConversationId().set(request.getConversationId());
                }
                chatParser = new ChatWorkflowStreamEventParser(mapper);
                workflowParser = null;
            } else {
                context = new WorkflowStreamAuditContext(true);
                workflowParser = new WorkflowStreamEventParser(mapper);
                chatParser = null;
            }
        }

        private void observe(ServerSentEvent<String> sse) {
            if (terminalStored || sse.data() == null || sse.data().isBlank()) {
                return;
            }
            JsonNode root;
            try {
                root = mapper.readTree(sse.data());
            } catch (JsonProcessingException e) {
                log.warn("无法解析 Dify 运行事件 runId={}", run.id());
                return;
            }
            String event = root.path("event").asText();
            if (capacityRejected!=null && "error".equals(event)
                    && "runtime_busy".equals(root.path("code").asText()) && context.getRunId().get()==null) {
                capacityRejected.run();
                deferred=true;
                return;
            }
            if (chatParser != null) {
                chatParser.parseEvent(event, root, context);
                String conversationId = root.path("conversation_id").asText("");
                if (!conversationId.isBlank()) {
                    context.getConversationId().set(conversationId);
                }
            } else {
                JsonNode data = root.path("data");
                if (!data.isObject() && ("error".equals(event) || event.startsWith("tts_message"))) {
                    data = root;
                }
                workflowParser.parseEvent(event, data.isObject() ? data : null, context);
            }
            WorkflowRun.Status status = terminalStatus(event, root);
            if (status != null) {
                terminal = new Terminal(status, sse.data(), trace(status, event));
                finish();
            }
        }

        private ExecutionTraceDTO trace(WorkflowRun.Status status, String event) {
            // 准入拒绝仍有运行单，未开始的请求不产生教学轨迹。
            if ("error".equals(event) && context.getRunId().get() == null) {
                return null;
            }
            context.getStatus().set(status.name());
            var trace = WorkflowStreamTraceBuilder.buildTrace(context, run.userId(), run.taskId(), inputs,
                    run.executionMode(), run.progressId(), mapper, context.getConversationId().get());
            trace.setId(run.id());
            trace.setTaskVersionId(run.taskVersionId());
            return trace;
        }

        private void finish() {
            if (terminalStored || deferred) {
                return;
            }
            Terminal observed = terminal;
            if (observed == null) {
                // 传输结束只说明客户端无法继续观察，引擎可能已执行带副作用的节点。
                store.markUnknown(run.id());
                stopService.onDisconnect(run);
            } else {
                store.recordTerminal(run.id(), observed.status(), observed.event(), observed.trace());
                terminalStored = true;
            }
        }
    }
}
