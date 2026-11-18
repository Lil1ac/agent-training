package com.agent.training.task.service;

import com.agent.training.common.exception.BusinessException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** 教学草稿生成使用独立的模型地址和凭据。 */
@Component
public class TaskAiModelClient {
    private static final int MAX_RESPONSE_BYTES = 512 * 1024;
    private static final int MAX_PLAN_CHARS = 128 * 1024;

    private final ObjectMapper mapper;
    private final HttpClient http;
    private final URI endpoint;
    private final String model;
    private final String apiKey;
    private final Duration timeout;

    @Autowired
    public TaskAiModelClient(ObjectMapper mapper,
                             @Value("${TASK_AI_COMPLETIONS_URL:}") String completionsUrl,
                             @Value("${TASK_AI_MODEL:}") String model,
                             @Value("${TASK_AI_API_KEY:}") String apiKey) {
        this(mapper, completionsUrl, model, apiKey, Duration.ofSeconds(42));
    }

    TaskAiModelClient(ObjectMapper mapper, String completionsUrl, String model, String apiKey, Duration timeout) {
        this.mapper = mapper;
        this.endpoint = parseEndpoint(completionsUrl.strip());
        this.model = model.strip();
        this.apiKey = apiKey.strip();
        this.timeout = timeout;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    public String generatePlan(String systemPrompt, String requirement) {
        if (!configured()) {
            throw new BusinessException(503, "AI 生成尚未配置，请联系管理员设置生成模型和接口地址。");
        }
        var payload = mapper.createObjectNode().put("model", model).put("stream", false);
        var messages = payload.putArray("messages");
        messages.addObject().put("role", "system").put("content", systemPrompt);
        messages.addObject().put("role", "user").put("content", requirement);
        HttpRequest request;
        try {
            var builder = HttpRequest.newBuilder(endpoint)
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .timeout(timeout)
                    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(payload)));
            if (!apiKey.isEmpty()) builder.header("Authorization", "Bearer " + apiKey);
            request = builder.build();
        } catch (IOException | IllegalArgumentException error) {
            throw new BusinessException(503, "AI 生成接口配置无效，请联系管理员检查。");
        }

        // 除响应头超时外，显式限制整个响应（包括缓慢或持续发送的响应体）。
        var pending = http.sendAsync(request, info -> new LimitedBody(
                info.headers().firstValueAsLong("Content-Length").orElse(-1) > MAX_RESPONSE_BYTES));
        try {
            return readPlan(pending.get(timeout.toMillis(), TimeUnit.MILLISECONDS));
        } catch (TimeoutException error) {
            throw timeoutError();
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new BusinessException(503, "AI 生成已中断，请重试。");
        } catch (ExecutionException error) {
            if (error.getCause() instanceof HttpTimeoutException) throw timeoutError();
            throw modelError();
        } finally {
            if (!pending.isDone()) pending.cancel(true);
        }
    }

    boolean configured() {
        return endpoint != null && !model.isEmpty();
    }

    private String readPlan(HttpResponse<byte[]> response) {
        if (response.statusCode() < 200 || response.statusCode() >= 300) throw modelError();
        try {
            JsonNode root = mapper.readTree(response.body());
            if (root == null) throw modelError();
            JsonNode choice = root.path("choices").path(0);
            JsonNode content = choice.path("message").path("content");
            if ("length".equals(choice.path("finish_reason").asText()) || !content.isTextual()
                    || content.textValue().isBlank() || content.textValue().length() > MAX_PLAN_CHARS) {
                throw modelError();
            }
            return content.textValue();
        } catch (IOException error) {
            throw modelError();
        }
    }

    private static URI parseEndpoint(String url) {
        try {
            URI uri = URI.create(url);
            if (("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
                    && uri.getHost() != null && uri.getUserInfo() == null && uri.getFragment() == null) {
                return uri;
            }
        } catch (IllegalArgumentException ignored) {
            // 模型配置无效时仍可使用手动创建和文件导入。
        }
        return null;
    }

    private static BusinessException modelError() {
        return new BusinessException(502, "AI 生成服务未返回有效结果，请稍后重试。");
    }

    private static BusinessException timeoutError() {
        return new BusinessException(504, "AI 生成超时，请稍后重试或简化实训要求。");
    }

    private static final class LimitedBody implements HttpResponse.BodySubscriber<byte[]> {
        private final CompletableFuture<byte[]> result = new CompletableFuture<>();
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private final boolean declaredTooLarge;
        private Flow.Subscription subscription;

        private LimitedBody(boolean declaredTooLarge) {
            this.declaredTooLarge = declaredTooLarge;
        }

        @Override
        public CompletionStage<byte[]> getBody() {
            return result;
        }

        @Override
        public void onSubscribe(Flow.Subscription value) {
            subscription = value;
            if (declaredTooLarge) {
                reject();
                return;
            }
            subscription.request(1);
        }

        @Override
        public void onNext(List<ByteBuffer> buffers) {
            for (ByteBuffer buffer : buffers) {
                if (buffer.remaining() > MAX_RESPONSE_BYTES - bytes.size()) {
                    reject();
                    return;
                }
                byte[] chunk = new byte[buffer.remaining()];
                buffer.get(chunk);
                bytes.writeBytes(chunk);
            }
            subscription.request(1);
        }

        @Override
        public void onError(Throwable error) {
            result.completeExceptionally(error);
        }

        @Override
        public void onComplete() {
            result.complete(bytes.toByteArray());
        }

        private void reject() {
            result.completeExceptionally(new IOException("task AI response too large"));
            subscription.cancel();
        }
    }
}
