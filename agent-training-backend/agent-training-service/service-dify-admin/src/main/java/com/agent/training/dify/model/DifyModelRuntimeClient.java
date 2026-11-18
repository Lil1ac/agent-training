package com.agent.training.dify.model;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

import java.time.Duration;
import java.util.UUID;

/** 模型运行副本的适配入口，与工作流运行客户端分离。 */
@Component
public class DifyModelRuntimeClient {
    private static final String API = "/internal/agent-training/v1/engine/model-registry";
    private final WebClient client;

    public DifyModelRuntimeClient(@Value("${models.runtime-url:http://127.0.0.1:5001}") String url,
                                  @Value("${models.runtime-token:}") String token) {
        client = WebClient.builder().baseUrl(url).defaultHeaders(h -> h.setBearerAuth(token))
                .codecs(codecs -> codecs.defaultCodecs().maxInMemorySize(4 * 1024 * 1024)).build();
    }

    public JsonNode discover() {
        return client.get().uri(API).retrieve().bodyToMono(JsonNode.class).block(Duration.ofSeconds(30));
    }

    public JsonNode synchronize(UUID sourceId, JsonNode payload) {
        return client.put().uri(API + "/providers/{id}", sourceId).contentType(MediaType.APPLICATION_JSON)
                .bodyValue(payload).retrieve().bodyToMono(JsonNode.class).block(Duration.ofSeconds(120));
    }
}
