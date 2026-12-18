package com.agent.training.runner;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.*;

class RunnerClientTest {
    private final String token = "sample".repeat(8);

    @Test
    void rejectsPlaintextRemoteAndPartialConfiguration() {
        assertThat(new RunnerClient("", "").configured()).isFalse();
        for (var url : new String[]{"", "http://school.example", "http://account@127.0.0.1",
                "http://127.0.0.1?query=test", "http://127.0.0.1#fragment"}) {
            assertThatThrownBy(() -> new RunnerClient(url, token)).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void sendsOnceAndChecksStatusBeforeUntrustedBody() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var calls = new AtomicInteger();
        server.createContext("/v1/code/python3", request -> {
            try (request) {
                request.getRequestBody().readAllBytes();
                if (!("Bearer " + token).equals(request.getRequestHeaders().getFirst("Authorization"))) {
                    request.sendResponseHeaders(401, -1);
                    return;
                }
                int i = calls.incrementAndGet();
                if (i == 1) request.getResponseHeaders().add("Location", "/v1/code/python3");
                String data = switch (i) {
                    case 2 -> "{\"error\":\"deadline\"}";
                    case 3 -> "{\"result\":{\"n\":1,\"n\":2}}";
                    case 4 -> "{\"error\":\"syntax_error\",\"line\":2,\"detail\":\"private\"}";
                    case 5 -> "{\"error\":\"script_failed\",\"line\":999999999999999}";
                    default -> "{\"result\":{\"n\":1}}";
                };
                var bytes = data.getBytes(StandardCharsets.UTF_8);
                request.sendResponseHeaders(i == 1 ? 307 : i == 2 || i == 4 || i == 5 ? 422 : 200, bytes.length);
                request.getResponseBody().write(bytes);
            }
        });
        server.start();
        try {
            var client = new RunnerClient("http://127.0.0.1:" + server.getAddress().getPort(), token);
            for (var problem : new RunnerClient.Problem[]{RunnerClient.Problem.UNKNOWN,
                    RunnerClient.Problem.DEADLINE, RunnerClient.Problem.OUTPUT}) {
                assertThatThrownBy(() -> client.script("python3", new byte[]{1}))
                        .isInstanceOfSatisfying(RunnerClient.Failure.class, ex -> assertThat(ex.problem()).isEqualTo(problem));
            }
            assertThatThrownBy(() -> client.script("python3", new byte[]{1}))
                    .isInstanceOfSatisfying(RunnerClient.Failure.class, ex -> {
                        assertThat(ex.problem()).isEqualTo(RunnerClient.Problem.SYNTAX);
                        assertThat(ex.line()).isEqualTo(2);
                        assertThat(ex.getMessage()).doesNotContain("private");
                    });
            assertThatThrownBy(() -> client.script("python3", new byte[]{1}))
                    .isInstanceOfSatisfying(RunnerClient.Failure.class, ex -> assertThat(ex.line()).isZero());
            assertThat(client.script("python3", new byte[]{1}).path("n").intValue()).isOne();
            assertThat(calls.get()).isEqualTo(6);
        } finally {
            server.stop(0);
        }
    }
}
