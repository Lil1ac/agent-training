package com.agent.training.lab.common.runtime.student;

import com.agent.training.resource.client.KnowledgeAccessClient;
import com.agent.training.lab.common.runtime.NodeCapabilities;
import com.agent.training.lab.common.runtime.dag.NodeJournal;
import com.agent.training.lab.common.runtime.dag.WorkflowDag;
import com.agent.training.lab.core.validation.WorkflowResourceAuthorization;
import com.agent.training.model.client.PlatformModelClient;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.mock;

class HttpNodeTest {
    private static final String GRAPH = """
            {"nodes":[
              {"id":"s","data":{"type":"start","variables":[{"variable":"q","type":"paragraph"}]}},
              {"id":"fetch","data":{"type":"http-request","endpoint":"catalog","arguments":{"keyword":{"ref":["s","q"]}}}},
              {"id":"end","data":{"type":"end","outputs":[{"variable":"answer","value_selector":["fetch","body"]}]}}],
             "edges":[{"source":"s","target":"fetch"},{"source":"fetch","target":"end"}]}
            """;
    private final HttpNodeRegistry endpoints = new HttpNodeRegistry();
    private final ObjectMapper json = new ObjectMapper();
    private final StudentWorkflowEngine engine = new StudentWorkflowEngine(json, mock(PlatformModelClient.class),
            mock(KnowledgeAccessClient.class), mock(WorkflowResourceAuthorization.class), mock(NodeCapabilities.class), endpoints);
    private final UUID user = UUID.randomUUID();
    private final AtomicInteger requests = new AtomicInteger();
    private final AtomicReference<String> observed = new AtomicReference<>();
    private HttpServer server;

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            try (exchange) {
                requests.incrementAndGet();
                var path = exchange.getRequestURI().getPath();
                observed.set(exchange.getRequestMethod().equals("GET") ? exchange.getRequestURI().getRawQuery()
                        : new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                switch (path) {
                    case "/redirect" -> {
                        exchange.getResponseHeaders().add("Location", "/ok");
                        exchange.sendResponseHeaders(302, -1);
                    }
                    case "/disconnect" -> { return; }
                    case "/slow" -> {
                        try { Thread.sleep(1500); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
                    }
                    case "/large" -> {
                        exchange.sendResponseHeaders(200, 70000);
                        exchange.getResponseBody().write(new byte[70000]);
                    }
                    default -> {
                        exchange.sendResponseHeaders(200, 2);
                        exchange.getResponseBody().write("ok".getBytes(StandardCharsets.UTF_8));
                    }
                }
            }
        });
        server.start();
    }

    @AfterEach
    void stop() { server.stop(0); engine.close(); }

    private void bind(String method, String path) {
        var url = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + path);
        endpoints.setEndpoints(Map.of("catalog", new HttpNodeRegistry.Endpoint(url, method, List.of("keyword"), 1)));
    }

    private StudentWorkflowEngine.Prepared prepare(String graph) throws Exception {
        return engine.prepare(user, json.readValue(graph, Map.class), Map.of("q", "a&b=2#123"));
    }

    private WorkflowDag.Result execute() throws Exception {
        return engine.execute(user, prepare(GRAPH), "r", Duration.ofSeconds(4), NodeJournal.NONE);
    }

    @Test
    void onlyNamedEndpointReceivesEncodedInputAndCursorCannotChangeTarget() throws Exception {
        assertThatThrownBy(() -> prepare(GRAPH)).isInstanceOf(IllegalArgumentException.class);
        bind("GET", "/ok");
        for (String field : List.of("url", "headers", "authorization", "method", "body")) {
            assertThatThrownBy(() -> prepare(GRAPH.replace("\"endpoint\":", "\"" + field + "\":\"x\",\"endpoint\":")))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> prepare(GRAPH.replace("keyword", "other"))).isInstanceOf(IllegalArgumentException.class);
        assertThat(requests).hasValue(0);
        var frozen = prepare(GRAPH);
        assertThat(execute().output("end").path("answer").asText()).isEqualTo("ok");
        assertThat(observed).hasValue("keyword=a%26b%3D2%23123");
        bind("POST", "/ok");
        assertThatThrownBy(() -> engine.verify(user, frozen)).hasMessageContaining("变化");
        assertThat(engine.execute(user, frozen, "x", Duration.ofSeconds(2), NodeJournal.NONE).output("end")).isNull();
        assertThat(requests).hasValue(1);
        assertThat(execute().output("fetch").path("status_code").intValue()).isEqualTo(200);
        assertThat(observed).hasValue("{\"keyword\":\"a&b=2#123\"}");
        assertThat(requests).hasValue(2);
    }

    @Test
    void neverFollowsRedirectOrRetriesAndPreservesUnknownWhenThePeerCloses() throws Exception {
        for (var path : List.of("/redirect", "/large", "/disconnect", "/slow")) {
            bind("POST", path);
            int before = requests.get();
            var result = execute();
            assertThat(result.output("end")).isNull();
            assertThat(requests.get()).isEqualTo(before + 1);
            if (path.equals("/disconnect") || path.equals("/slow")) {
                assertThat(result.nodes().get("fetch").status()).isEqualTo(WorkflowDag.Status.UNKNOWN);
            }
        }
    }
}
