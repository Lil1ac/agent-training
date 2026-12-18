package com.agent.training.runner;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import org.springframework.http.MediaType;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.netty.http.client.HttpClient;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.Set;

/** 客户端只持有本服务凭据。地址、路径、时限、重定向策略均不来自工作流。 */
public final class RunnerClient {
    private static final ObjectReader READER = new ObjectMapper().reader()
            .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .with(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);
    private final String base;
    private final String token;
    private final WebClient transport;

    public enum Problem {
        CAPACITY, DISABLED, INPUT_LIMIT, OUTPUT_LIMIT, DEADLINE, SYNTAX, ENTRY, SCRIPT, DOCUMENT, OUTPUT, UNKNOWN
    }
    public static final class Failure extends RuntimeException {
        private final Problem problem;
        private final int line;
        public Failure(Problem problem) { this(problem, 0); }
        private Failure(Problem problem, int line) {
            super(problem.name());
            this.problem = problem;
            this.line = line;
        }
        public Problem problem() { return problem; }
        public int line() { return line; }
    }

    public RunnerClient(String url, String token) {
        this.base = url == null ? "" : url.strip().replaceFirst("/$", "");
        this.token = token == null ? "" : token;
        if (base.isEmpty() && this.token.isEmpty()) {
            transport = null;
            return;
        }
        if (!allowed(base) || !this.token.matches("[a-zA-Z0-9_-]{32,128}")) {
            throw new IllegalArgumentException("请检查隔离执行服务地址和本服务令牌");
        }
        transport = WebClient.builder()
                .clientConnector(new ReactorClientHttpConnector(HttpClient.create().followRedirect(false).disableRetry(true)))
                .codecs(c -> c.defaultCodecs().maxInMemorySize(1600 * 1024)).build();
    }

    private static boolean allowed(String url) {
        try {
            URI uri = URI.create(url);
            return uri.getHost() != null && uri.getUserInfo() == null && uri.getQuery() == null && uri.getFragment() == null
                    && ("https".equals(uri.getScheme()) || "http".equals(uri.getScheme())
                    && Set.of("127.0.0.1", "[::1]").contains(uri.getHost()));
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    public boolean configured() { return transport != null; }

    public JsonNode script(String language, byte[] body) {
        if (!Set.of("python3", "javascript").contains(language)) throw new Failure(Problem.DISABLED);
        if (body.length > 128 * 1024) throw new Failure(Problem.INPUT_LIMIT);
        return send("/v1/code/" + language, body, MediaType.APPLICATION_JSON, 24);
    }

    public JsonNode document(String type, byte[] body) {
        if (!Set.of("pdf", "docx", "png", "jpeg").contains(type)) throw new Failure(Problem.DISABLED);
        if (body.length > 10 * 1024 * 1024) throw new Failure(Problem.INPUT_LIMIT);
        return send("/v1/documents/" + type, body, MediaType.APPLICATION_OCTET_STREAM, 80);
    }

    private JsonNode send(String path, byte[] body, MediaType mediaType, int seconds) {
        if (!configured()) throw new Failure(Problem.DISABLED);
        try {
            // 执行服务在时限到达后仍需清理容器，因此客户端留出收尾时间，无隐性重试。
            return transport.post().uri(URI.create(base + path))
                    .headers(h -> h.setBearerAuth(token)).contentType(mediaType).contentLength(body.length)
                    .bodyValue(body).exchangeToMono(response -> response.bodyToMono(byte[].class)
                            .defaultIfEmpty(new byte[0]).map(bytes -> parse(response.statusCode().value(), bytes)))
                    .timeout(Duration.ofSeconds(seconds)).block();
        } catch (Failure known) {
            throw known;
        } catch (RuntimeException disconnected) {
            // 网络断开时不推测远端是否成功，也不把携带请求上下文的异常写入事件。
            throw new Failure(Problem.UNKNOWN);
        }
    }

    private static JsonNode parse(int status, byte[] bytes) {
        if (status == 429) throw new Failure(Problem.CAPACITY);
        if (status == 413) throw new Failure(Problem.INPUT_LIMIT);
        if (status == 401 || status == 403 || status == 404 || status == 503) throw new Failure(Problem.DISABLED);
        if (status != 200 && status != 422) throw new Failure(Problem.UNKNOWN);
        try {
            JsonNode body = READER.readTree(bytes);
            if (status == 422) {
                // 错误正文与堆栈不得进入工作流，仅提取受限的行号，脚本节点还要复核源码范围。
                var location = body.path("line");
                int line = location.isIntegralNumber() && location.canConvertToInt() ? location.intValue() : 0;
                var problem = switch (body.path("error").asText()) {
                    case "syntax_error" -> Problem.SYNTAX;
                    case "missing_entry" -> Problem.ENTRY;
                    case "deadline" -> Problem.DEADLINE;
                    case "script_failed" -> Problem.SCRIPT;
                    case "document_failed" -> Problem.DOCUMENT;
                    case "output_limit" -> Problem.OUTPUT_LIMIT;
                    case "invalid_request", "invalid_output" -> Problem.OUTPUT;
                    default -> Problem.UNKNOWN;
                };
                boolean scriptLine = problem == Problem.SYNTAX || problem == Problem.SCRIPT;
                throw new Failure(problem, scriptLine && line > 0 && line <= 16384 ? line : 0);
            }
            if (!body.path("result").isObject() || body.size() != 1) throw new Failure(Problem.OUTPUT);
            return body.get("result");
        } catch (IOException invalid) {
            throw new Failure(Problem.OUTPUT);
        }
    }
}
