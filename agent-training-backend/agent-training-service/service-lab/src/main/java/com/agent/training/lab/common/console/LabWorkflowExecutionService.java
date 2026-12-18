package com.agent.training.lab.common.console;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.lab.common.runtime.WorkflowRun;
import com.agent.training.lab.common.runtime.WorkflowRunAuditPublisher;
import com.agent.training.lab.common.runtime.WorkflowRunQueueStream;
import com.agent.training.lab.common.runtime.WorkflowRunResponse;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import java.util.UUID;

/** 统一读取已受理的运行单。执行和终态写入只由学生工作流协调器负责。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LabWorkflowExecutionService {

    private final WorkflowRunAuditPublisher publisher;
    private final ObjectMapper mapper;
    private final WorkflowRunQueueStream queueStream;

    public boolean isRunning(UUID userId) {
        return queueStream.hasPending(userId);
    }

    public Flux<ServerSentEvent<String>> replayStream(WorkflowRun run) {
        if (run.terminalEvent() == null) return queueStream.observe(run);
        var terminal = ServerSentEvent.builder(run.terminalEvent());
        if ("error".equals(readEvent(run.terminalEvent()).path("event").asText())) {
            terminal.event("error");
        }
        return Flux.just(receipt(run), terminal.build());
    }

    public WorkflowRun.BlockingResult replayBlocking(WorkflowRun run) {
        var result = replayStream(run)
                .filter(event -> event.data() != null && !event.data().isBlank())
                .map(event -> readEvent(event.data()))
                .<WorkflowRunResponse>handle((event, sink) -> {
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
            publisher.deliverNow(run.id());
        } catch (DataAccessException e) {
            log.warn("暂无法即时投递审计 runId={}", run.id());
        }
        return new WorkflowRun.BlockingResult(run.id(), result);
    }

    private WorkflowRunResponse blockingResult(JsonNode event) {
        var result = mapper.convertValue(event.path("data"), WorkflowRunResponse.class);
        result.setWorkflowRunId(event.path("workflow_run_id").asText(result.getId()));
        return result;
    }

    private ServerSentEvent<String> receipt(WorkflowRun run) {
        var payload = mapper.createObjectNode().put("event", "run_receipt");
        payload.set("data", mapper.valueToTree(run.receipt()));
        return ServerSentEvent.builder(payload.toString()).event("run_receipt").build();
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

    private static BusinessException resultUnknown() {
        return new BusinessException("run_result_unknown", "未收到图引擎终态，请核对原运行单");
    }
}
