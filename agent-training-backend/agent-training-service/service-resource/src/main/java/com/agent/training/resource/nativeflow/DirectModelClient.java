package com.agent.training.resource.nativeflow;

import com.agent.training.workflow.client.NodeRuntimeClient.Workload;
import com.agent.training.common.workflow.plan.WorkflowPlan;
import com.agent.training.model.dto.PlatformModelBinding;
import com.agent.training.workflow.client.NodeRuntimeClient.Completion;
import com.agent.training.workflow.client.NodeRuntimeClient.Prompt;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.MediaType;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.netty.http.client.HttpClient;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Semaphore;

/** 独立部署的 OpenAI 兼容端点。只有资源服务接触密钥，模型名与地址均由部署配置指定。 */
@Component
public class DirectModelClient {
    private final ObjectMapper json;
    private final WebClient client;
    private final PlatformModelBinding chat;
    private final PlatformModelBinding embedding;
    private final PlatformModelBinding reranker;
    private final Semaphore rerankSlots = new Semaphore(2);
    private final ModelEndpoint endpoint;
    private final ModelQuota quota;
    private final Semaphore inferenceSlots;
    private final Semaphore embeddingSlots = new Semaphore(4);

    public static final class Busy extends RuntimeException {}
    public static final class Uncertain extends RuntimeException {}

    DirectModelClient(ObjectMapper json, ModelEndpoint endpoint) {
        this(json, endpoint, "");
    }

    DirectModelClient(ObjectMapper json, ModelEndpoint endpoint, String customRerank) {
        this(json, endpoint, customRerank, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    DirectModelClient(ObjectMapper json, ModelEndpoint endpoint,
                      @org.springframework.beans.factory.annotation.Value("${workflow.model.rerank:}") String customRerank,
                      ModelQuota quota) {
        this.quota = quota;
        this.json = json;
        this.endpoint = endpoint;
        this.inferenceSlots = new Semaphore(endpoint.chatLimit());
        String base = endpoint.base, name = endpoint.name, embed = endpoint.embedding;
        long revision = endpoint.revision;
        if (endpoint.ecnu && !customRerank.isBlank()) throw new IllegalArgumentException("校方模型不接受自定义重排配置");
        String rank = endpoint.ecnu ? "ecnu-rerank" : customRerank;
        if (name.isBlank() && embed.isBlank() && rank.isBlank()) {
            client = null;
            chat = embedding = reranker = null;
            return;
        }
        URI uri;
        try { uri = URI.create(base); }
        catch (IllegalArgumentException invalid) { throw new IllegalArgumentException("平台模型地址无效"); }
        if (uri.getHost() == null || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null
                || !"https".equals(uri.getScheme()) && !("http".equals(uri.getScheme())
                && Set.of("127.0.0.1", "[::1]", "localhost").contains(uri.getHost()))
                || revision < 1 || rank.length() > 255 || name.length() > 255 || embed.length() > 255) {
            throw new IllegalArgumentException("请检查模型服务地址、版本和名称");
        }
        String url = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
        chat = binding("llm", name, url, revision);
        embedding = binding("text-embedding", embed, url, revision);
        reranker = binding("rerank", rank, url, revision);
        var builder = WebClient.builder().baseUrl(url)
                .clientConnector(new ReactorClientHttpConnector(HttpClient.create().disableRetry(true).followRedirect(false)))
                .codecs(c -> c.defaultCodecs().maxInMemorySize(4 * 1024 * 1024));
        if (!endpoint.token.isBlank()) builder.defaultHeaders(headers -> headers.setBearerAuth(endpoint.token));
        client = builder.build();
    }

    private PlatformModelBinding binding(String type, String model, String url, long revision) {
        if (model.isBlank()) return null;
        UUID id = UUID.nameUUIDFromBytes(("training/platform/" + type + "/" + model).getBytes(StandardCharsets.UTF_8));
        // 保持 ID 稳定。切换地址、模型或运维修订后禁止在旧尝试中继续采样。
        long version = UUID.nameUUIDFromBytes((url + "\n" + id + "\n" + revision)
                .getBytes(StandardCharsets.UTF_8)).getLeastSignificantBits() & 0x000f_ffff_ffff_ffffL;
        return new PlatformModelBinding(id, type, "platform", model, version + 1);
    }

    public PlatformModelBinding binding(String type) {
        return switch (type) {
            case "llm" -> chat;
            case "text-embedding" -> embedding;
            case "rerank" -> reranker;
            default -> null;
        };
    }

    public Completion complete(Prompt prompt) {
        if (chat == null || prompt == null || prompt.actor() == null || !chat.equals(prompt.model())
                || prompt.messages() == null || prompt.messages().isEmpty() || prompt.messages().size() > 16
                || prompt.parameters() == null) throw new IllegalArgumentException("模型不可用或修订不一致");
        int total = 0;
        for (var message : prompt.messages()) {
            if (message == null || message.role() == null || !Set.of("user", "assistant", "system").contains(message.role())
                    || message.content() == null || (total += message.content().length()) > 64000) {
                throw new IllegalArgumentException("模型消息无效");
            }
        }
        var body = json.createObjectNode().put("model", chat.model()).put("stream", false);
        body.set("messages", json.valueToTree(prompt.messages()));
        var parameters = WorkflowPlan.modelParameters(json.valueToTree(prompt.parameters()));
        endpoint.validate(parameters);
        var format = endpoint.format(prompt.contract());
        if (!format.isEmpty()) body.set("response_format", json.valueToTree(format));
        parameters.forEach((name, value) -> body.set(name, json.valueToTree(value)));
        var result = request(inferenceSlots, "/chat/completions", body, 50, prompt.workload(),
                chat.model(), endpoint.chatLimit(), parameters.getOrDefault("max_tokens", 4096).intValue());
        var text = result.at("/choices/0/message/content");
        if (!text.isTextual() || text.asText().isBlank() || text.asText().length() > 64000
                || text.asText().indexOf('\0') >= 0) throw new Uncertain();
        return new Completion(text.textValue(), tokens(result.at("/usage/prompt_tokens")),
                tokens(result.at("/usage/completion_tokens")));
    }

    private Long tokens(JsonNode value) {
        return value.isIntegralNumber() && value.canConvertToLong() && value.asLong() >= 0 ? value.asLong() : null;
    }

    /** 只接受位置与分数，返回的正文和来源始终取自授权后的数据库候选。 */
    List<Integer> rerank(String question, List<String> documents, int limit, Workload workload) {
        if (reranker == null || question == null || question.isBlank() || documents == null || limit < 1
                || limit > documents.size() || limit > 10 || documents.size() > 16
                || documents.stream().anyMatch(text -> text == null || text.isBlank() || text.length() > 4000)) {
            throw new IllegalArgumentException("请检查重排模型或候选资料");
        }
        var result = request(rerankSlots, "/rerank", Map.of("model", reranker.model(), "query", question,
                "documents", documents, "return_documents", false, "top_n", limit), 12, workload, reranker.model(), 2, 0).path("results");
        if (!result.isArray() || result.size() != limit) throw new Uncertain();
        var scores = new java.util.HashMap<Integer, Double>();
        for (var item : result) {
            var index = item.path("index");
            var score = item.path("relevance_score");
            if (!index.isIntegralNumber() || !index.canConvertToInt() || index.intValue() < 0
                    || index.intValue() >= documents.size() || !score.isNumber() || !Double.isFinite(score.doubleValue())
                    || scores.putIfAbsent(index.intValue(), score.doubleValue()) != null) throw new Uncertain();
        }
        return scores.keySet().stream().sorted(java.util.Comparator.<Integer>comparingDouble(scores::get)
                .reversed().thenComparingInt(i -> i)).toList();
    }

    public List<float[]> embed(List<String> texts, Workload workload) {
        if (embedding == null || texts == null || texts.isEmpty() || texts.size() > 32
                || texts.stream().anyMatch(text -> text == null || text.length() > 4000 || text.isBlank())) {
            throw new IllegalArgumentException("请检查向量模型和输入文本");
        }
        var batches = endpoint.batches(texts);
        if (batches.size() == 1) return embedBatch(texts, workload);
        // 每批响应从 index=0 开始编号。全部批次成功后再交给索引写入方。
        var ordered = new java.util.ArrayList<float[]>(texts.size());
        for (var batch : batches) ordered.addAll(embedBatch(batch, workload));
        return ordered;
    }

    private List<float[]> embedBatch(List<String> texts, Workload workload) {
        var response = request(embeddingSlots, "/embeddings", Map.of("model", embedding.model(), "input", texts),
                15, workload, embedding.model(), 4, 0);
        var data = response.path("data");
        if (!data.isArray() || data.size() != texts.size()) throw new Uncertain();
        int size = data.get(0).path("embedding").size();
        if (!endpoint.acceptsDimension(size)) throw new Uncertain();
        var result = new float[texts.size()][];
        for (var entry : data) {
            var position = entry.path("index");
            var vector = entry.path("embedding");
            int index = position.asInt(-1);
            if (!position.isIntegralNumber() || !position.canConvertToInt() || index < 0 || index >= texts.size()
                    || result[index] != null || !vector.isArray() || vector.size() != size) throw new Uncertain();
            var values = new float[size];
            double norm = 0;
            for (int i = 0; i < size; i++) {
                if (!vector.get(i).isNumber()) throw new Uncertain();
                float n = vector.get(i).floatValue();
                if (!Float.isFinite(n)) throw new Uncertain();
                values[i] = n;
                norm += (double) n * n;
            }
            if (norm == 0) throw new Uncertain();
            double length = Math.sqrt(norm);
            for (int i = 0; i < size; i++) values[i] = (float) (values[i] / length);
            result[index] = values;
        }
        return Arrays.asList(result);
    }

    private JsonNode request(Semaphore slots, String path, Object body, int seconds, Workload workload,
                             String model, int limit, int outputAllowance) {
        if (workload == null) throw new IllegalArgumentException("缺少内部请求来源");
        if (!slots.tryAcquire()) throw new Busy();
        ModelQuota.Ticket ticket = null;
        ModelQuota.Outcome outcome = ModelQuota.Outcome.UNKNOWN;
        JsonNode usage = null;
        try {
            // 使用发送体 UTF-8 字节数保守估算，不能把它当作供应商实际报告的输入 token。
            if (quota != null) {
                int estimate = json.valueToTree(body).toString().getBytes(StandardCharsets.UTF_8).length;
                ticket = quota.acquire(model, workload, limit, estimate, outputAllowance, seconds);
            }
            var result = client.post().uri(path).contentType(MediaType.APPLICATION_JSON).bodyValue(body)
                    .retrieve().bodyToMono(JsonNode.class).block(Duration.ofSeconds(seconds));
            if (result == null) throw new Uncertain();
            usage = result.path("usage");
            outcome = ModelQuota.Outcome.CONFIRMED;
            return result;
        } catch (Busy beforeSend) {
            throw beforeSend;
        } catch (WebClientResponseException response) {
            // 仅使用校方明确约定的拒绝码。不能透传供应商正文，也不能把断流或服务端故障当成未执行。
            if (endpoint.ecnu) {
                int status = response.getStatusCode().value();
                if (status == 429 || status == 401 || status == 403 || status == 422) outcome = ModelQuota.Outcome.REJECTED;
                switch (status) {
                    case 429 -> throw new Busy();
                    case 401, 403, 422 -> throw new IllegalArgumentException("校方模型拒绝请求，请检查令牌、访问权限或模型参数");
                }
            }
            throw new Uncertain();
        } catch (RuntimeException failure) {
            // 网络异常可能包含供应商响应和请求内容。只传播未确认状态，不自动重发。
            throw new Uncertain();
        } finally {
            try {
                if (ticket != null) quota.settle(ticket, outcome, usage);
            } finally {
                slots.release();
            }
        }
    }
}
