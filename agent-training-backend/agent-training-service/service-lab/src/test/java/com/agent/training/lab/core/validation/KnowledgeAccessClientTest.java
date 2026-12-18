package com.agent.training.lab.core.validation;

import com.agent.training.common.config.FeignInnerConfig;
import com.agent.training.resource.client.KnowledgeAccessClient;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import feign.Feign;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.openfeign.support.SpringMvcContract;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KnowledgeAccessClientTest {
    @Test
    void http200BusinessRejectionCannotBypassKnowledgeReadiness() throws Exception {
        var body = new AtomicReference<>("{\"code\":200,\"data\":true}");
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/internal/knowledge/authorize", exchange -> {
            exchange.getRequestBody().readAllBytes();
            byte[] contents = body.get().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, contents.length);
            exchange.getResponseBody().write(contents);
            exchange.close();
        });
        server.start();
        try {
            var json = new ObjectMapper();
            // 使用真实 Feign HTTP 调用，防止 mock 掩盖 void 返回值跳过解码的问题。
            var client = Feign.builder().contract(new SpringMvcContract())
                    .encoder((value, type, template) -> {
                        try { template.body(json.writeValueAsString(value)); }
                        catch (com.fasterxml.jackson.core.JsonProcessingException error) {
                            throw new feign.codec.EncodeException("Invalid test request", error);
                        }
                    })
                    .decoder(new FeignInnerConfig(json).feignDecoder())
                    .target(KnowledgeAccessClient.class, "http://127.0.0.1:" + server.getAddress().getPort());
            var authorization = new WorkflowResourceAuthorization(client);
            var graph = Map.<String, Object>of("dataset_id", UUID.randomUUID().toString());
            UUID user = UUID.randomUUID();
            assertThatCode(() -> authorization.authorize(user, graph)).doesNotThrowAnyException();
            body.set("{\"code\":500,\"data\":null,\"message\":\"knowledge rebuilding\",\"error\":{\"code\":\"knowledge_not_ready\",\"message\":\"knowledge rebuilding\"}}");
            assertThatThrownBy(() -> authorization.authorize(user, graph)).hasMessageContaining("knowledge rebuilding")
                    .isInstanceOfSatisfying(com.agent.training.common.exception.BusinessException.class,
                            error -> org.assertj.core.api.Assertions.assertThat(error.getErrorCode()).isEqualTo("knowledge_not_ready"));
            body.set("{\"code\":200,\"data\":null}");
            assertThatThrownBy(() -> authorization.authorize(user, graph)).hasMessageContaining("未确认可检索");
        } finally {
            server.stop(0);
        }
    }
}
