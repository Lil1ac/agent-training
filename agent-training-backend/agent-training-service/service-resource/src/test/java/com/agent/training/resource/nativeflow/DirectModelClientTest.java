package com.agent.training.resource.nativeflow;

import com.agent.training.workflow.client.NodeRuntimeClient.OutputContract;
import com.agent.training.workflow.client.NodeRuntimeClient.Workload;
import com.agent.training.workflow.client.NodeRuntimeClient.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.*;

class DirectModelClientTest {
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void bindsTheExactModelAndRevisionAndReordersEmbeddingIndices() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var count = new AtomicInteger();
        server.createContext("/v1", exchange -> {
            count.incrementAndGet();
            try (exchange) {
                var body = json.readTree(exchange.getRequestBody());
                boolean chat = "/v1/chat/completions".equals(exchange.getRequestURI().getPath());
                if (!"Bearer fixture".equals(exchange.getRequestHeaders().getFirst("Authorization"))
                        || !body.get("model").asText().equals(chat ? "model" : "embed")) {
                    exchange.sendResponseHeaders(403, -1);
                    return;
                }
                String response = chat
                        ? "{\"choices\":[{\"message\":{\"content\":\"独立运行\"}}],\"usage\":{\"prompt_tokens\":10,\"completion_tokens\":2}}"
                        : "{\"data\":[{\"index\":1,\"embedding\":[0,1]},{\"index\":0,\"embedding\":[1,0]}]}";
                var bytes = response.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        try {
            var url = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
            var direct = new DirectModelClient(json, new ModelEndpoint(url, "model", "fixture", "embed", 1L, "", ""));
            var model = direct.binding("llm");
            var prompt = new Prompt(UUID.randomUUID(), model, List.of(new Message("user", "问")), Map.of("max_tokens", 12), Workload.INTERACTIVE, OutputContract.TEXT);
            assertThat(direct.complete(prompt)).isEqualTo(new Completion("独立运行", 10L, 2L));
            var newer = new DirectModelClient(json, new ModelEndpoint(url, "model", "fixture", "embed", 2L, "", ""));
            assertThat(newer.binding("llm").id()).isEqualTo(model.id());
            assertThatThrownBy(() -> newer.complete(prompt)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> direct.complete(new Prompt(prompt.actor(), model, prompt.messages(),
                    Map.of("unsupported", 12), Workload.INTERACTIVE, OutputContract.TEXT))).isInstanceOf(IllegalArgumentException.class);
            var vectors = direct.embed(List.of("甲", "乙"), Workload.INTERACTIVE);
            assertThat(vectors.get(0)).containsExactly(1f, 0f);
            assertThat(vectors.get(1)).containsExactly(0f, 1f);
            assertThat(count).hasValue(2);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void emptyCatalogDoesNotInventAModelAndInsecureRemoteAddressIsRejected() {
        var empty = new DirectModelClient(json, new ModelEndpoint("", "", "", "", 1L, "", ""));
        assertThat(empty.binding("llm")).isNull();
        for (String address : List.of("http://example.org", "https://user:password@example.org/v1",
                "https://example.org/v1?token=secret", "file:///test")) {
            assertThatThrownBy(() -> new DirectModelClient(json, new ModelEndpoint(address, "model", "", "", 1, "", "")))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageNotContaining(address);
        }
    }
}
