package com.agent.training.dify.knowledge;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.HttpStatusCodeException;

import java.net.InetSocketAddress;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KnowledgeRuntimeHttpTest {
    @Test void noParsedContentResponseIsNotAnError() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> { exchange.sendResponseHeaders(204, -1); exchange.close(); });
        server.start();
        try {
            var client = new DifyKnowledgeRuntimeClient("http://127.0.0.1:" + server.getAddress().getPort(), "test-token");
            var job = new KnowledgeSyncStore.Job(UUID.randomUUID(), "document", "doc", "dataset",
                    new ObjectMapper().createObjectNode(), "copy", 1, false, "INDEXING", null, null);
            org.assertj.core.api.Assertions.assertThat(client.content(job)).isNull();
        } finally { server.stop(0); }
    }
    @Test
    void emptyBusyResponsePreservesHttpStatusForRetry() throws Exception {
        // Dify 在副本被索引任务锁定时返回空 409；使用真实 HTTP 验证客户端错误分类。
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            exchange.getRequestBody().readAllBytes();
            exchange.sendResponseHeaders(409, -1);
            exchange.close();
        });
        server.start();
        try {
            var client = new DifyKnowledgeRuntimeClient("http://127.0.0.1:" + server.getAddress().getPort(), "test-token");
            var payload = new ObjectMapper().createObjectNode().put("revision", 1).put("deleted", false);
            var job = new KnowledgeSyncStore.Job(UUID.randomUUID(), "dataset", "dataset", "dataset",
                    payload, null, 1, false, "PENDING", null, null);
            assertThatThrownBy(() -> client.synchronize(job, payload))
                    .isInstanceOfSatisfying(HttpStatusCodeException.class,
                            exception -> org.assertj.core.api.Assertions.assertThat(exception.getStatusCode().value()).isEqualTo(409));
        } finally {
            server.stop(0);
        }
    }
}
