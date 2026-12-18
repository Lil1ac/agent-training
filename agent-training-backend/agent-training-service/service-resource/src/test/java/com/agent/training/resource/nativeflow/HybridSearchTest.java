package com.agent.training.resource.nativeflow;

import com.agent.training.workflow.client.NodeRuntimeClient.Workload;
import com.agent.training.resource.knowledge.KnowledgeGradingCorpus;
import com.agent.training.resource.service.StudentKnowledgeDatasetService;
import com.agent.training.model.dto.PlatformModelBinding;
import com.agent.training.workflow.client.NodeRuntimeClient.Query;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class HybridSearchTest {
    private final UUID actor = UUID.randomUUID();
    private final UUID dataset = UUID.randomUUID();
    private final NativeIndexStore index = mock(NativeIndexStore.class);
    private final KnowledgeGradingCorpus corpus = mock(KnowledgeGradingCorpus.class);
    private final DirectModelClient models = mock(DirectModelClient.class);
    private final NativeSearch search = new NativeSearch(mock(StudentKnowledgeDatasetService.class), corpus, index, models);
    private final PlatformModelBinding rerank = new PlatformModelBinding(UUID.randomUUID(), "rerank", "platform", "test", 9L);

    @Test void reciprocalRankFusionDeduplicatesWithinDocumentAndPreservesProvenance() {
        var a = row("A");
        var b = row("B");
        var c = row("C");
        when(corpus.readableRevision(dataset, actor)).thenReturn("r1");
        when(models.binding("text-embedding")).thenReturn(new PlatformModelBinding(UUID.randomUUID(),
                "text-embedding", "platform", "vec", 3L));
        when(index.vectorCount(dataset, 3L)).thenReturn(3);
        var q = new float[]{1, 0};
        when(models.embed(List.of("提问"), Workload.INTERACTIVE)).thenReturn(List.of(q));
        when(index.semantic(eq(dataset), eq(3L), same(q), anyInt())).thenReturn(List.of(c, b));
        when(index.lexical(eq(dataset), eq("提问"), anyInt())).thenReturn(List.of(a, b));
        var merged = search.search(new Query(actor, dataset, "HYBRID", "提问", 3, null, "r1", Workload.INTERACTIVE));
        assertThat(merged).hasSize(3);
        assertThat(merged.get(0).segmentId()).isEqualTo(b.segment());
        assertThat(merged.get(0).documentId()).isEqualTo(b.document());
        assertThat(merged.get(0).datasetId()).isEqualTo(dataset);
        when(models.binding("rerank")).thenReturn(rerank);
        when(models.rerank(eq("提问"), anyList(), eq(1), eq(Workload.INTERACTIVE))).thenReturn(List.of(1));
        var result = search.search(new Query(actor, dataset, "HYBRID", "提问", 1, rerank, "r1", Workload.INTERACTIVE));
        assertThat(result).containsExactly(merged.get(1));
    }

    @Test void neverSendsCandidatesAfterTheCorpusOrRerankerChanges() {
        when(corpus.readableRevision(dataset, actor)).thenReturn("r1", "r2");
        when(models.binding("rerank")).thenReturn(rerank);
        when(index.lexical(any(), any(), anyInt())).thenReturn(List.of(row("私有正文"), row("其他")));
        var request = new Query(actor, dataset, "FULL_TEXT", "问", 1, rerank, "r1", Workload.INTERACTIVE);
        assertThatThrownBy(() -> search.search(request)).isInstanceOf(IllegalArgumentException.class);
        when(corpus.readableRevision(dataset, actor)).thenReturn("r1");
        when(models.binding("rerank")).thenReturn(null);
        assertThatThrownBy(() -> search.search(request)).isInstanceOf(IllegalArgumentException.class);
        verify(models, never()).rerank(any(), any(), anyInt(), eq(Workload.INTERACTIVE));
    }

    @Test void cohereContractValidatesPositionsAndNeverRetriesMalformedAnswers() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var calls = new AtomicInteger();
        var json = new ObjectMapper();
        server.createContext("/v1/rerank", exchange -> {
            try (exchange) {
                int n = calls.getAndIncrement();
                var body = json.readTree(exchange.getRequestBody());
                if (!body.path("model").asText().equals("rank") || body.path("return_documents").asBoolean(true)
                        || body.path("top_n").asInt() != 2 || body.path("documents").size() != 2) {
                    exchange.sendResponseHeaders(400, -1);
                    return;
                }
                byte[] bytes = ("""
                        {"results":[{"index":1,"relevance_score":0.9},{"index":%d,"relevance_score":0.3}]}
                        """.formatted(n)).getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        try {
            var endpoint = new ModelEndpoint("http://127.0.0.1:" + server.getAddress().getPort() + "/v1",
                    "chat", "", "embed", 1L, "", "");
            var direct = new DirectModelClient(json, endpoint, "rank");
            assertThat(direct.rerank("问", List.of("甲", "乙"), 2, Workload.INTERACTIVE)).containsExactly(1, 0);
            for (int i = 0; i < 2; i++) assertThatThrownBy(() -> direct.rerank("问", List.of("甲", "乙"), 2, Workload.INTERACTIVE))
                    .isInstanceOf(DirectModelClient.Uncertain.class);
            assertThat(calls).hasValue(3);
        } finally {
            server.stop(0);
        }
    }

    private NativeIndexStore.Entry row(String body) {
        return new NativeIndexStore.Entry(UUID.randomUUID(), UUID.randomUUID(), body, 3L, null);
    }
}
