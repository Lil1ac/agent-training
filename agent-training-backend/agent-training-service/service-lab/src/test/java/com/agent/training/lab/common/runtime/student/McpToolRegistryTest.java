package com.agent.training.lab.common.runtime.student;

import com.agent.training.common.workflow.plan.WorkflowPlan;
import com.agent.training.lab.common.runtime.dag.WorkflowDag.NodeFailure;
import com.agent.training.lab.common.runtime.dag.WorkflowDag.Status;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.*;

class McpToolRegistryTest {
    private final ObjectMapper json = new ObjectMapper();
    private final McpToolRegistry registry = new McpToolRegistry();
    private final List<String> calls = new CopyOnWriteArrayList<>();
    private HttpServer server;
    private URI url;

    @BeforeEach
    void open() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/mcp", this::respond);
        server.start();
        url = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/mcp");
        register("1");
    }

    private void register(String revision) {
        registry.setTools(Map.of("catalog", new McpToolRegistry.Tool(url, "book_lookup", "查找书目",
                Map.of("query", "string"), "test-secret", revision, 4, true)));
    }

    private void respond(HttpExchange exchange) throws IOException {
        try (exchange) {
            var headers = exchange.getRequestHeaders();
            if (!"Bearer test-secret".equals(headers.getFirst("Authorization"))) return;
            if ("DELETE".equals(exchange.getRequestMethod())) {
                if ("s1".equals(headers.getFirst("Mcp-Session-Id"))) calls.add("DELETE");
                exchange.sendResponseHeaders(204, -1);
                return;
            }
            var request = json.readTree(exchange.getRequestBody());
            String method = request.path("method").asText();
            if (!"initialize".equals(method) && (!"2025-11-25".equals(headers.getFirst("MCP-Protocol-Version"))
                    || !"s1".equals(headers.getFirst("Mcp-Session-Id")))) return;
            calls.add(method);
            if ("notifications/initialized".equals(method)) {
                exchange.sendResponseHeaders(202, -1);
                return;
            }
            var reply = json.createObjectNode().put("jsonrpc", "2.0");
            reply.set("id", request.path("id"));
            var result = reply.putObject("result");
            boolean sse = false;
            if ("initialize".equals(method)) {
                result.put("protocolVersion", "2025-11-25");
                result.putObject("capabilities").putObject("tools");
                result.putObject("serverInfo").put("name", "fixture").put("version", "1");
                exchange.getResponseHeaders().set("Mcp-Session-Id", "s1");
            } else {
                if (!"book_lookup".equals(request.at("/params/name").asText())) return;
                var query = request.at("/params/arguments/query").asText();
                switch (query) {
                    case "disconnect" -> { return; }
                    case "wrong-id" -> reply.put("id", "unrelated");
                    case "redirect" -> {
                        exchange.getResponseHeaders().add("Location", "/mcp");
                        exchange.sendResponseHeaders(307, -1);
                        return;
                    }
                    case "error" -> result.put("isError", true);
                    case "sse" -> sse = true;
                    default -> { }
                }
                result.putArray("content").addObject().put("type", "text").put("text", "书目");
            }
            exchange.getResponseHeaders().add("Content-Type", sse ? "text/event-stream" : "application/json");
            String body = sse ? ": open\r\n\r\ndata: {\"jsonrpc\":\"2.0\",\"method\":\"notifications/progress\"}\r\n\r\n"
                    + "event: message\r\ndata: " + reply + "\r\n\r\n" : reply.toString();
            byte[] data = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, data.length);
            exchange.getResponseBody().write(data);
        }
    }

    @AfterEach
    void close() { server.stop(0); }

    @Test
    void jsonAndEventStreamShareTypedSignatureAndSessionLifecycle() {
        var tools = registry.bind(List.of("mcp.catalog"));
        assertThat(tools.signature("mcp.catalog").inputs()).isEqualTo(Map.of("query", WorkflowPlan.Kind.TEXT));
        for (String form : List.of("json", "sse")) {
            calls.clear();
            assertThat(tools.invoke("mcp.catalog", json.createObjectNode().put("query", form))
                    .path("text").asText()).isEqualTo("书目");
            assertThat(calls).containsExactly("initialize", "notifications/initialized", "tools/call", "DELETE");
        }
    }

    @Test
    void invalidArgumentsAndUnknownToolsNeverLeaveTheProcess() {
        var tools = registry.bind(List.of("mcp.catalog"));
        assertThatThrownBy(() -> registry.bind(List.of("mcp.unregistered"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> tools.invoke("mcp.catalog", json.createObjectNode().put("query", 1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> tools.invoke("math.calculate", json.createObjectNode()))
                .isInstanceOf(IllegalArgumentException.class);
        register("2");
        assertThat(tools.revision()).isNotEqualTo(registry.bind(List.of("mcp.catalog")).revision());
        assertThatThrownBy(() -> tools.invoke("mcp.catalog", json.createObjectNode().put("query", "x")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(calls).isEmpty();
    }

    @Test
    void errorsAndUncertainDeliveryNeverTriggerSecondDispatch() {
        var tools = registry.bind(List.of("mcp.catalog"));
        for (String query : List.of("disconnect", "wrong-id", "error", "redirect")) {
            calls.clear();
            assertThatThrownBy(() -> tools.invoke("mcp.catalog", json.createObjectNode().put("query", query)))
                    .isInstanceOfSatisfying(NodeFailure.class, error -> assertThat(error.status())
                            .isEqualTo(query.equals("error") ? Status.FAILED : Status.UNKNOWN));
            assertThat(calls).containsExactly("initialize", "notifications/initialized", "tools/call", "DELETE");
        }
    }
}
