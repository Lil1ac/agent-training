package com.agent.training.dify.knowledge;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.net.http.HttpClient;

/** 私有能力 Client：认证与 HTTP 细节不进入资料管理业务。 */
@Component
public class DifyKnowledgeRuntimeClient {
    private final RestClient client;
    private final String token;
    private static final String ROOT = "/internal/agent-training/v1/engine/knowledge-copy/datasets/";

    public DifyKnowledgeRuntimeClient(@Value("${DIFY_SNAPSHOT_RUNTIME_URL:http://127.0.0.1:5001}") String url,
                                     @Value("${DIFY_SNAPSHOT_RUNTIME_TOKEN:}") String token) {
        this.token = token;
        // 后台请求间隔较长，使用独立 HttpClient 管理连接，避免旧 HttpURLConnection
        // 复用已被 Dify 关闭的空闲连接，导致首次上传报 SocketException。
        var http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
                .version(HttpClient.Version.HTTP_1_1).build();
        var factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(90));
        client = RestClient.builder().baseUrl(url).requestFactory(factory).build();
    }

    public JsonNode synchronize(KnowledgeSyncStore.Job job, JsonNode payload) {
        requireToken();
        return client.put().uri(path(job)).headers(h -> h.setBearerAuth(token)).body(payload)
                .retrieve().body(JsonNode.class);
    }

    public JsonNode status(KnowledgeSyncStore.Job job) {
        requireToken();
        return client.get().uri(path(job)).headers(h -> h.setBearerAuth(token)).retrieve().body(JsonNode.class);
    }

    public JsonNode content(KnowledgeSyncStore.Job job) {
        requireToken();
        return client.get().uri(path(job) + "/content").headers(h -> h.setBearerAuth(token)).exchange((request, response) -> {
            // Spring 6.1 对空 204 仍可能尝试 JsonNode 转换，先处理无内容阶段。
            if (response.getStatusCode().value() == 204) return null;
            if (response.getStatusCode().isError()) {
                new org.springframework.web.client.DefaultResponseErrorHandler()
                        .handleError(request.getURI(), request.getMethod(), response);
            }
            return response.bodyTo(JsonNode.class);
        });
    }

    public com.dify.infra.app.knowledge.segment.dto.SegmentListResponse segments(
            String datasetId, String documentId, Integer page, Integer limit) {
        requireToken();
        return client.get().uri(builder -> builder.path(ROOT + "{dataset}/documents/{document}/segments")
                        .queryParam("page", page == null ? 1 : page).queryParam("limit", limit == null ? 20 : limit)
                        .build(datasetId, documentId))
                .headers(h -> h.setBearerAuth(token)).retrieve()
                .body(com.dify.infra.app.knowledge.segment.dto.SegmentListResponse.class);
    }

    private String path(KnowledgeSyncStore.Job job) {
        return ROOT + job.datasetId() + (job.kind().equals("document") ? "/documents/" + job.sourceId() : "");
    }

    private void requireToken() {
        if (token == null || token.isBlank()) throw new IllegalStateException("Knowledge runtime token is missing");
    }
}
