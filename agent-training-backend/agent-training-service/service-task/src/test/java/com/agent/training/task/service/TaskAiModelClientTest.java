package com.agent.training.task.service;

import com.agent.training.common.exception.BusinessException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TaskAiModelClientTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private HttpServer server;

    @BeforeEach
    void startLocalModel() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.start();
    }

    @AfterEach
    void stopLocalModel() {
        if (server != null) server.stop(0);
    }

    @Test
    void sendsStandardChatFieldsAndUsesDedicatedBearerKey() {
        var received = new AtomicReference<JsonNode>();
        var auth = new AtomicReference<String>();
        server.createContext("/v1/chat/completions", exchange -> {
            try (exchange) {
                received.set(mapper.readTree(exchange.getRequestBody()));
                auth.set(exchange.getRequestHeaders().getFirst("Authorization"));
                byte[] body = "{\"choices\":[{\"message\":{\"content\":\"{}\"},\"finish_reason\":\"stop\"}]}"
                        .getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            }
        });

        assertThat(client("/v1/chat/completions", Duration.ofSeconds(4)).generatePlan("system", "teacher")).isEqualTo("{}");
        assertThat(auth.get()).isEqualTo("Bearer test-model-key");
        JsonNode body = received.get();
        assertThat(body.size()).isEqualTo(3);
        assertThat(body.path("model").asText()).isEqualTo("test-model");
        assertThat(body.path("stream").asBoolean()).isFalse();
        assertThat(body.at("/messages/0/role").asText()).isEqualTo("system");
        assertThat(body.at("/messages/0/content").asText()).isEqualTo("system");
        assertThat(body.at("/messages/1/role").asText()).isEqualTo("user");
        assertThat(body.at("/messages/1/content").asText()).isEqualTo("teacher");
    }

    @Test
    void doesNotFollowRedirectOrEchoProviderBody() {
        var destinationRequests = new AtomicInteger();
        server.createContext("/redirect", exchange -> {
            try (exchange) {
                exchange.getResponseHeaders().add("Location", "/destination");
                byte[] body = "provider-private-error".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(307, body.length);
                exchange.getResponseBody().write(body);
            }
        });
        server.createContext("/destination", exchange -> {
            try (exchange) {
                destinationRequests.incrementAndGet();
                exchange.sendResponseHeaders(400, -1);
            }
        });

        assertThatThrownBy(() -> client("/redirect", Duration.ofSeconds(4)).generatePlan("system", "teacher"))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.getCode()).isEqualTo(502);
                    assertThat(error.getMessage()).doesNotContain("provider-private-error");
                });
        assertThat(destinationRequests.get()).isZero();
    }

    @Test
    void rejectsOversizedChunkedResponse() {
        server.createContext("/oversized", exchange -> {
            try (exchange) {
                exchange.sendResponseHeaders(200, 0);
                exchange.getResponseBody().write(new byte[600 * 1024]);
            } catch (IOException ignored) {
                // 客户端主动取消超过上限的响应。
            }
        });
        assertThatThrownBy(() -> client("/oversized", Duration.ofSeconds(4)).generatePlan("system", "teacher"))
                .isInstanceOfSatisfying(BusinessException.class, error -> assertThat(error.getCode()).isEqualTo(502));
    }

    @Test
    void timeLimitCoversStalledResponseBodyAfterHeaders() {
        var release = new CountDownLatch(1);
        server.createContext("/stalled", exchange -> {
            try (exchange) {
                exchange.sendResponseHeaders(200, 0);
                exchange.getResponseBody().write('{');
                exchange.getResponseBody().flush();
                release.await(6, TimeUnit.SECONDS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } catch (IOException ignored) {
                // 超时后客户端会关闭连接。
            }
        });
        try {
            assertThatThrownBy(() -> client("/stalled", Duration.ofSeconds(1)).generatePlan("system", "teacher"))
                    .isInstanceOfSatisfying(BusinessException.class, error -> assertThat(error.getCode()).isEqualTo(504));
        } finally {
            release.countDown();
        }
    }

    @Test
    void missingModelConfigurationDoesNotMakeARequest() {
        var unavailable = new TaskAiModelClient(mapper, "", "", "");
        assertThatThrownBy(() -> unavailable.generatePlan("system", "teacher"))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.getCode()).isEqualTo(503);
                    assertThat(error.getMessage()).contains("尚未配置");
                });
    }

    private TaskAiModelClient client(String path, Duration timeout) {
        return new TaskAiModelClient(mapper, "http://127.0.0.1:" + server.getAddress().getPort() + path,
                "test-model", "test-model-key", timeout);
    }
}
