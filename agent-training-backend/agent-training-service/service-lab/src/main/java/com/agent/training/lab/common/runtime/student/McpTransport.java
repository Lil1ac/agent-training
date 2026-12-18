package com.agent.training.lab.common.runtime.student;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.netty.http.client.HttpClient;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import static com.agent.training.lab.common.runtime.dag.WorkflowDag.*;

/** 有界、一次调用一个会话的 MCP Streamable HTTP 客户端。没有后台订阅、自动重连或插件下载。 */
final class McpTransport {
    static final String VERSION = "2025-11-25";
    private static final String SESSION = "Mcp-Session-Id";
    private static final String VERSION_HEADER = "MCP-Protocol-Version";
    private final ObjectMapper json = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
    private final WebClient client = WebClient.builder()
            .clientConnector(new ReactorClientHttpConnector(HttpClient.create().followRedirect(false).disableRetry(true)))
            .codecs(c -> c.defaultCodecs().maxInMemorySize(64 * 1024)).build();
    private final Semaphore slots = new Semaphore(8);

    ObjectNode invoke(McpToolRegistry.Tool tool, ObjectNode args) {
        if (args.toString().getBytes(StandardCharsets.UTF_8).length > 8192) throw failure();
        if (!slots.tryAcquire()) throw new NodeFailure(Status.BUSY);
        try {
            return new Session(tool).call(args);
        } finally {
            slots.release();
        }
    }

    private record Reply(int status, HttpHeaders headers, byte[] bytes) {}

    private final class Session {
        private final McpToolRegistry.Tool tool;
        private final long deadline;
        private String id;
        private boolean dispatched;

        Session(McpToolRegistry.Tool tool) {
            this.tool = tool;
            deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(tool.timeoutSeconds());
        }

        ObjectNode call(ObjectNode args) {
            try {
                var init = request("initialize").put("id", 1);
                var setup = init.putObject("params").put("protocolVersion", VERSION);
                setup.putObject("capabilities");
                setup.putObject("clientInfo").put("name", "training-lab").put("version", "1");
                Reply response = post(init, false, false);
                String session = response.headers().getFirst(SESSION);
                if (session != null) {
                    if (!session.matches("[!-~]{1,256}") || response.headers().get(SESSION).size() != 1) throw failure();
                    id = session;
                }
                var server = rpc(response, 1);
                if (!VERSION.equals(server.path("protocolVersion").asText()) || !server.at("/capabilities/tools").isObject()) {
                    throw failure();
                }
                var accepted = post(request("notifications/initialized"), true, false);
                if (accepted.status() != 202 || accepted.bytes().length != 0) throw failure();
                var call = request("tools/call").put("id", 2);
                call.putObject("params").put("name", tool.remoteName()).set("arguments", args);
                var result = rpc(post(call, true, true), 2);
                if (result.has("isError") && (!result.path("isError").isBoolean() || result.path("isError").asBoolean())) {
                    throw failure();
                }
                var content = result.path("content");
                if (!content.isArray() || content.isEmpty() || content.size() > 32) throw failure();
                var out = new StringBuilder();
                for (var item : content) {
                    if (!"text".equals(item.path("type").textValue()) || !item.path("text").isTextual()) throw failure();
                    if (!out.isEmpty()) out.append('\n');
                    out.append(item.path("text").textValue());
                }
                if (out.length() > 8000 || out.indexOf("\0") >= 0
                        || !tool.token().isEmpty() && out.indexOf(tool.token()) >= 0) throw failure();
                return json.createObjectNode().put("text", out.toString());
            } catch (NodeFailure known) {
                throw known;
            } catch (RuntimeException | IOException invalid) {
                // 工具派发后，错配的响应、截断或断连都不足以证明调用失败。
                throw dispatched ? new NodeFailure(Status.UNKNOWN) : failure();
            } finally {
                if (id != null) release();
            }
        }

        private ObjectNode request(String method) {
            return json.createObjectNode().put("jsonrpc", "2.0").put("method", method);
        }

        private void headers(HttpHeaders headers, boolean initialized) {
            if (!tool.token().isEmpty()) headers.setBearerAuth(tool.token());
            if (initialized) headers.set(VERSION_HEADER, VERSION);
            if (id != null) headers.set(SESSION, id);
        }

        private Reply post(ObjectNode body, boolean initialized, boolean toolCall) {
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0) throw failure();
            var request = client.post().uri(tool.url()).contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
                    .headers(h -> headers(h, initialized)).bodyValue(body);
            dispatched = toolCall;
            return request.exchangeToMono(r -> r.bodyToMono(byte[].class).defaultIfEmpty(new byte[0])
                            .map(bytes -> new Reply(r.statusCode().value(), r.headers().asHttpHeaders(), bytes)))
                    .timeout(Duration.ofNanos(remaining)).block();
        }

        private void release() {
            try {
                // 资源清理失败不能抹掉已经收到的结果，也不能重新执行工具。
                client.method(HttpMethod.DELETE).uri(tool.url()).headers(h -> headers(h, true))
                        .exchangeToMono(r -> r.releaseBody()).timeout(Duration.ofSeconds(1)).block();
            } catch (RuntimeException ignored) {
                // 服务端可能不支持 DELETE，仍应配置短会话过期时间。
            }
        }
    }

    private JsonNode rpc(Reply reply, int id) throws IOException {
        if (reply.status() == 429) throw new NodeFailure(Status.BUSY);
        if (reply.status() == 401 || reply.status() == 403 || reply.status() == 404) throw failure();
        if (reply.status() != 200) throw new IOException();
        var media = reply.headers().getContentType();
        var text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(reply.bytes())).toString();
        JsonNode body;
        if (media != null && MediaType.APPLICATION_JSON.isCompatibleWith(media)) body = json.readTree(text);
        else if (media != null && MediaType.TEXT_EVENT_STREAM.isCompatibleWith(media)) body = eventStream(text);
        else throw new IOException();
        if (body == null || !"2.0".equals(body.path("jsonrpc").textValue()) || !body.path("id").isIntegralNumber()
                || !body.path("id").canConvertToInt() || body.path("id").intValue() != id
                || body.has("result") == body.has("error")) throw new IOException();
        if (body.has("error")) {
            if (!body.at("/error/code").isIntegralNumber() || !body.at("/error/message").isTextual()) throw new IOException();
            throw failure();
        }
        if (!body.path("result").isObject()) throw new IOException();
        return body.get("result");
    }

    /** 支持有界的 POST 响应流和进度通知，拒绝反向请求、多份结果及未闭合的帧。 */
    private JsonNode eventStream(String text) throws IOException {
        JsonNode result = null;
        StringBuilder data = new StringBuilder();
        int count = 0;
        var lines = text.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        for (int i = 0; i < lines.length - 1; i++) {
            String line = lines[i];
            if (line.startsWith("data:")) {
                if (!data.isEmpty()) data.append('\n');
                data.append(line.substring(line.startsWith("data: ") ? 6 : 5));
            } else if (line.isEmpty() && !data.isEmpty()) {
                if (++count > 64) throw new IOException();
                var item = json.readTree(data.toString());
                data.setLength(0);
                if (item == null || !"2.0".equals(item.path("jsonrpc").textValue())) throw new IOException();
                if (!item.has("id") && item.path("method").asText().startsWith("notifications/")) continue;
                if (item.has("method") || result != null) throw new IOException();
                result = item;
            }
        }
        if (!data.isEmpty() || !lines[lines.length - 1].isEmpty()) throw new IOException();
        return result;
    }

    private static NodeFailure failure() {
        return new NodeFailure(Status.FAILED, Problem.TOOL_FAILED);
    }
}
