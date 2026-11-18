package com.agent.training.lab.common.runtime;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.task.dto.TaskAuthoringRequest;
import com.dify.infra.console.request.DifyWorkflowRunRequest;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class TaskAuthoringModelService {
    private static final UUID SCOPE_ID = UUID.nameUUIDFromBytes("agent-training/task-authoring".getBytes(StandardCharsets.UTF_8));
    private static final Duration TIMEOUT = Duration.ofSeconds(41);
    private static final int TEXT_LIMIT = 128 * 1024;
    private static final Set<String> BUSY_CODES = Set.of("runtime_busy", "workflow_running");
    private final GraphSnapshotRunClient engine;
    private final ObjectMapper mapper;

    public String generate(TaskAuthoringRequest authoring) {
        validate(authoring);
        // 只执行服务端固定的模型调用图。老师的需求始终是输入值，不作为运行图执行。
        Map<String, Object> graph = loadGraph(authoring);
        var input = new DifyWorkflowRunRequest();
        input.setInputs(Map.of("instructions", authoring.instructions(), "requirement", authoring.requirement()));
        UUID author = UUID.nameUUIDFromBytes(("task-authoring/" + authoring.teacherId()).getBytes(StandardCharsets.UTF_8));
        UUID runId = UUID.randomUUID();
        return engine.stream(graph, GraphSnapshotRunClient.APP_MODE_WORKFLOW, input, author, SCOPE_ID, runId)
                .<String>handle((event, sink) -> {
                    String text = output(event, authoring, runId);
                    if (text != null) sink.next(text);
                })
                .next()
                .timeout(TIMEOUT, Mono.error(new BusinessException(504, "平台模型生成超时。")))
                .switchIfEmpty(Mono.error(TaskAuthoringModelService::failed))
                .block();
    }

    private static void validate(TaskAuthoringRequest input) {
        if (input == null || input.teacherId() == null || !nonblank(input.provider(), 255) || !nonblank(input.model(), 255)
                || !nonblank(input.instructions(), 20_000) || !nonblank(input.requirement(), 2_000)) {
            throw new BusinessException(400, "任务生成请求格式不正确。");
        }
    }

    private static boolean nonblank(String text, int limit) {
        return text != null && !text.isBlank() && text.length() <= limit;
    }

    private Map<String, Object> loadGraph(TaskAuthoringRequest authoring) {
        try (var stream = new ClassPathResource("task-authoring/model-workflow.json").getInputStream()) {
            JsonNode graph = mapper.readTree(stream);
            ObjectNode model = (ObjectNode) graph.at("/graph/nodes/1/data/model");
            model.put("provider", authoring.provider()).put("name", authoring.model());
            return mapper.convertValue(graph, new TypeReference<>() {});
        } catch (IOException error) {
            throw new BusinessException(503, "任务生成工作流暂不可用。");
        }
    }

    private String output(ServerSentEvent<String> event, TaskAuthoringRequest authoring, UUID runId) {
        if (event.data() == null || "ping".equals(event.event())) return null;
        JsonNode message;
        try {
            message = mapper.readTree(event.data());
        } catch (JsonProcessingException error) {
            throw failed();
        }
        if (message == null) return null;
        if ("error".equals(message.path("event").asText())) {
            if (BUSY_CODES.contains(message.path("code").asText())) {
                throw new BusinessException(429, "平台模型正忙，请稍后重试。");
            }
            throw failed();
        }
        if (!"workflow_finished".equals(message.path("event").asText())) return null;
        JsonNode run = message.path("data");
        String text = run.path("outputs").path("plan").textValue();
        if (!"succeeded".equalsIgnoreCase(run.path("status").asText()) || !nonblank(text, TEXT_LIMIT)) throw failed();
        // 只记录模型标识、运行编号和用量，教学需求与模型正文不写入日志或学生执行轨迹。
        log.info("实训任务生成模型已完成 provider={} model={} runId={} tokens={}",
                authoring.provider(), authoring.model(), runId, run.path("total_tokens").asLong());
        return text;
    }

    private static BusinessException failed() {
        return new BusinessException(502, "平台模型未返回有效的教学配方。");
    }
}
