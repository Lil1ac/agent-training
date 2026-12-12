package com.agent.training.lab.common.runtime;

import com.agent.training.common.exception.BusinessException;
import com.dify.infra.console.converter.DifyWorkflowConverter;
import com.dify.infra.console.request.DifyWorkflowRunRequest;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** 将本次运行图和输入交给 Dify 引擎的内网客户端。 */
@Component
public class GraphSnapshotRunClient {

    public static final String APP_MODE_WORKFLOW = "workflow";
    public static final String APP_MODE_ADVANCED_CHAT = "advanced-chat";
    private static final String ENGINE_API = "/internal/agent-training/v1/engine";
    private final WebClient client;
    private final Duration timeout;
    private final DifyWorkflowConverter converter;
    private final ObjectMapper mapper;

    public GraphSnapshotRunClient(
            @Value("${workflow.runtime.dify-snapshot-url:http://127.0.0.1:5001}") String snapshotUrl,
            @Value("${workflow.runtime.dify-snapshot-token:}") String snapshotToken,
            @Value("${workflow.runtime.timeout-seconds:180}") long timeoutSeconds,
            DifyWorkflowConverter converter, ObjectMapper mapper) {
        if (snapshotToken.isBlank()) {
            throw new IllegalArgumentException("DIFY_SNAPSHOT_RUNTIME_TOKEN is required for the Dify engine");
        }
        this.client = WebClient.builder()
                .baseUrl(snapshotUrl)
                .defaultHeaders(headers -> headers.setBearerAuth(snapshotToken))
                .build();
        this.timeout = Duration.ofSeconds(timeoutSeconds);
        this.converter = converter;
        this.mapper = mapper;
    }

    public boolean isRunning(UUID userId) {
        return Boolean.TRUE.equals(client.get().uri(ENGINE_API + "/users/{user}/running", userId)
                .retrieve().bodyToMono(JsonNode.class)
                .map(result -> result.path("running").asBoolean())
                .timeout(Duration.ofSeconds(1))
                .onErrorReturn(false)
                .block());
    }

    public boolean stop(UUID userId, UUID taskId, String runTaskId) {
        return Boolean.TRUE.equals(client.post().uri(ENGINE_API + "/runs/{taskId}/stop", runTaskId)
                .bodyValue(Map.of("user", userId, "task_id", taskId))
                .exchangeToMono(response -> {
                    if (response.statusCode().value() == 404) {
                        return response.releaseBody().thenReturn(false);
                    }
                    if (response.statusCode().value() == 202) {
                        return response.bodyToMono(JsonNode.class).map(body -> body.path("accepted").asBoolean());
                    }
                    return response.createError();
                })
                .timeout(Duration.ofSeconds(5))
                .onErrorMap(error -> new BusinessException("workflow_stop_failed", "停止工作流失败，请稍后重试"))
                .block());
    }

    public String upload(UUID userId, UUID taskId, String mode, Resource file) {
        MultipartBodyBuilder parts = new MultipartBodyBuilder();
        parts.part("user", userId.toString());
        parts.part("task_id", taskId.toString());
        parts.part("mode", mode);
        parts.part("file", file);
        return client.post().uri(ENGINE_API + "/files")
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .bodyValue(parts.build())
                .retrieve().bodyToMono(JsonNode.class)
                .map(result -> result.path("id").asText())
                .filter(id -> !id.isBlank())
                .switchIfEmpty(Mono.error(new IllegalStateException("Missing upload ID")))
                .timeout(Duration.ofSeconds(60))
                .onErrorMap(error -> new BusinessException("file_upload_failed", "上传文件失败，请检查类型与大小"))
                .block();
    }

    public byte[] textToAudio(UUID userId, String text) {
        return client.post().uri(ENGINE_API + "/speech/text-to-audio")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("user", userId, "text", text))
                .retrieve().bodyToMono(byte[].class)
                .timeout(Duration.ofSeconds(60))
                .onErrorMap(error -> new BusinessException("speech_tts_failed", "文字转语音失败，请检查 Dify 工作区的语音模型"))
                .block();
    }

    public String audioToText(UUID userId, Resource file, String contentType) {
        MultipartBodyBuilder parts = new MultipartBodyBuilder();
        parts.part("user", userId.toString());
        var filePart = parts.part("file", file);
        if (contentType != null && !contentType.isBlank()) {
            filePart.contentType(MediaType.parseMediaType(contentType));
        }
        return client.post().uri(ENGINE_API + "/speech/audio-to-text")
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .bodyValue(parts.build())
                .retrieve().bodyToMono(JsonNode.class)
                .map(result -> result.path("text").asText())
                .timeout(Duration.ofSeconds(60))
                .onErrorMap(error -> new BusinessException("speech_stt_failed", "语音转文字失败，请检查音频格式和 Dify 工作区的语音模型"))
                .block();
    }

    public Flux<ServerSentEvent<String>> stream(Map<String, Object> source, String mode,
                                               DifyWorkflowRunRequest request, UUID userId, UUID taskId, UUID runId) {
        return stream("/runs/stream", source, mode, request, userId, taskId, runId);
    }

    public Flux<ServerSentEvent<String>> streamEvaluationCase(Map<String, Object> source, DifyWorkflowRunRequest request,
            UUID userId, UUID taskId, UUID runId, UUID submissionId, int caseIndex) {
        // 仅评测 worker 从已领取的明细生成路由。学生请求的图和输入不能切换互斥范围。
        String path = "/evaluations/" + submissionId + "/cases/" + caseIndex + "/stream";
        return stream(path, source, APP_MODE_WORKFLOW, request, userId, taskId, runId);
    }

    private Flux<ServerSentEvent<String>> stream(String path, Map<String, Object> source, String mode,
            DifyWorkflowRunRequest request, UUID userId, UUID taskId, UUID runId) {
        // 转换器会补全边的 handle，因此只交给它本次运行的深拷贝。
        Map<String, Object> copy = mapper.convertValue(source, new TypeReference<>() {});
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("graph", converter.convertToDifyDSL(copy));
        body.put("mode", mode);
        body.put("user", userId);
        putGraphMetadata(body, copy, "environment_variables");
        putGraphMetadata(body, copy, "conversation_variables");
        body.put("run_id", runId);
        body.put("task_id", taskId);
        putGraphMetadata(body, copy, "features");
        if (request != null) {
            if (request.getInputs() != null) body.put("inputs", request.getInputs());
            if (request.getQuery() != null) body.put("query", request.getQuery());
            if (request.getConversationId() != null && !request.getConversationId().isBlank()) {
                body.put("conversation_id", request.getConversationId());
            }
            if (request.getFiles() != null) body.put("files", request.getFiles());
            if (request.getParentMessageId() != null && !request.getParentMessageId().isBlank()) {
                body.put("parent_message_id", request.getParentMessageId());
            }
        }
        JsonNode snapshot = mapper.valueToTree(body);
        return client.post().uri(ENGINE_API + path)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.TEXT_EVENT_STREAM)
                .bodyValue(snapshot)
                .retrieve()
                .bodyToFlux(new ParameterizedTypeReference<ServerSentEvent<String>>() {})
                // 绝对时限覆盖图执行和网络等待，到期关闭上游连接。
                .takeUntilOther(Mono.delay(timeout)
                        .then(Mono.error(new BusinessException("graph_engine_timeout", "工作流执行超时"))))
                .onErrorMap(error -> !(error instanceof BusinessException),
                        error -> new BusinessException("graph_engine_unavailable", "图引擎暂不可用，请检查运行服务"));
    }

    private void putGraphMetadata(Map<String, Object> body, Map<String, Object> source, String key) {
        Object value = source.get(key);
        if (value == null && source.get("workflow") instanceof Map<?, ?> workflow) {
            value = workflow.get(key);
        }
        if (value != null) body.put(key, value);
    }
}
