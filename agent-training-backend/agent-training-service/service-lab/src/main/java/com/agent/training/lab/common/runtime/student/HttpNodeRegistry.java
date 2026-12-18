package com.agent.training.lab.common.runtime.student;

import com.agent.training.common.workflow.plan.WorkflowPlan.Http;
import com.agent.training.lab.common.runtime.dag.WorkflowDag;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.http.MediaType;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.util.UriComponentsBuilder;
import reactor.core.publisher.Mono;
import reactor.netty.http.client.HttpClient;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.Semaphore;

import static com.agent.training.lab.common.runtime.dag.WorkflowDag.*;

/** 地址和请求方法由受信任的部署配置固定。只配置允许全体学员使用、无凭据的教学端点。 */
@Component
@ConfigurationProperties(prefix = "workflow.http")
public class HttpNodeRegistry {
    private volatile Map<String, Endpoint> endpoints = Map.of();
    private final Semaphore slots = new Semaphore(8);
    private final WebClient client = WebClient.builder()
            .clientConnector(new ReactorClientHttpConnector(HttpClient.create().followRedirect(false).disableRetry(true)))
            .codecs(c -> c.defaultCodecs().maxInMemorySize(64 * 1024))
            .build();

    public record Endpoint(URI url, String method, List<String> parameters, int timeoutSeconds) {
        public Endpoint {
            parameters = parameters == null ? List.of() : List.copyOf(parameters);
            if (url == null || url.getHost() == null || url.getUserInfo() != null || url.getQuery() != null
                    || url.getFragment() != null || !"https".equals(url.getScheme()) && !("http".equals(url.getScheme())
                    && Set.of("127.0.0.1", "[::1]").contains(url.getHost()))
                    || !("GET".equals(method) || "POST".equals(method)) || timeoutSeconds < 1 || timeoutSeconds > 15
                    || parameters.size() > 12 || Set.copyOf(parameters).size() != parameters.size()
                    || parameters.stream().anyMatch(name -> !name.matches("[a-zA-Z_][a-zA-Z0-9_-]{0,63}"))) {
                throw new IllegalArgumentException("请检查 HTTP 教学端点地址、方法、参数和时限");
            }
        }

        String revision() {
            return WorkflowDag.fingerprint(url.toASCIIString(), method, String.join(",", parameters), Integer.toString(timeoutSeconds));
        }
    }

    public record Description(String name, String method, List<String> parameters) {}

    public void setEndpoints(Map<String, Endpoint> endpoints) {
        if (endpoints.size() > 64 || endpoints.keySet().stream().anyMatch(key -> !key.matches("[A-Za-z_][A-Za-z0-9_-]{0,63}"))) {
            throw new IllegalArgumentException("HTTP 教学端点名称或数量无效");
        }
        this.endpoints = Map.copyOf(endpoints);
    }

    public List<Description> descriptions() {
        return new TreeMap<>(endpoints).entrySet().stream().map(e ->
                new Description(e.getKey(), e.getValue().method(), e.getValue().parameters())).toList();
    }

    Endpoint resolve(Http plan) {
        var endpoint = endpoints.get(plan.endpoint());
        if (endpoint == null || !Set.copyOf(endpoint.parameters()).equals(plan.arguments().keySet())) {
            throw new IllegalArgumentException("HTTP 端点未开放或参数声明有变化");
        }
        return endpoint;
    }

    JsonNode execute(Http plan, String revision, Map<String, JsonNode> inputs) {
        var endpoint = resolve(plan);
        if (!endpoint.revision().equals(revision)) throw new NodeFailure(Status.FAILED);
        var args = JsonNodeFactory.instance.objectNode();
        for (var name : endpoint.parameters()) args.set(name, plan.arguments().get(name).read(inputs));
        if (args.toString().getBytes(StandardCharsets.UTF_8).length > 8192) throw new NodeFailure(Status.FAILED);
        WebClient.RequestHeadersSpec<?> request;
        if (endpoint.method().equals("GET")) {
            var target = UriComponentsBuilder.fromUri(endpoint.url());
            // 每个值按 URI 变量独立编码，学员输入不能追加查询项或改写地址。
            var values = new TreeMap<String, String>();
            args.fields().forEachRemaining(field -> {
                values.put(field.getKey(), field.getValue().asText());
                target.queryParam(field.getKey(), "{" + field.getKey() + "}");
            });
            var uri = target.encode().buildAndExpand(values).toUri();
            if (uri.toASCIIString().length() > 8192) throw new NodeFailure(Status.FAILED);
            request = client.get().uri(uri);
        } else {
            request = client.post().uri(endpoint.url()).contentType(MediaType.APPLICATION_JSON).bodyValue(args);
        }
        if (!slots.tryAcquire()) throw new NodeFailure(Status.BUSY);
        try {
            return request.exchangeToMono(response -> {
                var status = response.statusCode();
                if (status.is3xxRedirection()) {
                    return response.releaseBody().then(Mono.<JsonNode>error(new NodeFailure(Status.FAILED)));
                }
                return response.bodyToMono(byte[].class).defaultIfEmpty(new byte[0]).<JsonNode>map(bytes -> {
                    var text = new String(bytes, StandardCharsets.UTF_8);
                    if (text.indexOf('\0') >= 0 || text.length() > 64000) throw new NodeFailure(Status.FAILED);
                    return JsonNodeFactory.instance.objectNode().put("body", text).put("status_code", status.value());
                });
            }).timeout(Duration.ofSeconds(endpoint.timeoutSeconds()))
                    .onErrorMap(ex -> !(ex instanceof NodeFailure), ex -> new NodeFailure(Status.UNKNOWN)).block();
        } finally {
            slots.release();
        }
    }
}
