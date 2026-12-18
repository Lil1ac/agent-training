package com.agent.training.resource.nativeflow;

import com.agent.training.resource.knowledge.KnowledgeGradingCorpus;
import com.agent.training.resource.service.StudentKnowledgeDatasetService;
import com.agent.training.workflow.client.NodeRuntimeClient.Document;
import com.agent.training.workflow.client.NodeRuntimeClient.Passage;
import com.agent.training.workflow.client.NodeRuntimeClient.Query;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.Semaphore;

@Service
@RequiredArgsConstructor
public class NativeSearch {
    private final StudentKnowledgeDatasetService datasets;
    private final KnowledgeGradingCorpus corpus;
    private final NativeIndexStore index;
    private final DirectModelClient models;
    private final Semaphore slots = new Semaphore(4);

    public List<Passage> search(Query query) {
        if (query == null || query.workload() == null || query.actor() == null || query.dataset() == null || query.limit() < 1 || query.limit() > 10
                || query.method() == null || !Set.of("FULL_TEXT", "SEMANTIC", "HYBRID").contains(query.method())
                || query.question() == null || query.question().isBlank()
                || query.question().codePointCount(0, query.question().length()) > 2000) {
            throw new IllegalArgumentException("检索参数无效");
        }
        if (!slots.tryAcquire()) throw new DirectModelClient.Busy();
        try {
            String before = authorize(query);
            if (query.expectedRevision() != null && !query.expectedRevision().equals(before)) {
                throw new IllegalArgumentException("语料版本已变化");
            }
            var reranker = query.reranker();
            if (reranker != null && !reranker.equals(models.binding("rerank"))) {
                throw new IllegalArgumentException("重排模型不可用或版本已变化");
            }
            boolean hybrid = query.method().equals("HYBRID");
            int window = hybrid || reranker != null ? Math.max(10, query.limit() * 4) : query.limit();
            var candidates = candidates(query, window, hybrid);
            int size = Math.min(query.limit(), candidates.size());
            if (reranker != null && size > 0) {
                // 读取索引期间可能撤销共享。发给重排服务前再次校验，不发送对象键、文档 ID 或原文件。
                checkRevision(before, query);
                var selected = candidates.subList(0, Math.min(16, candidates.size()));
                var order = models.rerank(query.question(), selected.stream().map(NativeIndexStore.Entry::body).toList(), size, query.workload());
                candidates = order.stream().map(selected::get).toList();
            }
            checkRevision(before, query);
            return candidates.stream().limit(size)
                    .map(row -> new Passage(query.dataset(), row.document(), row.segment(), row.body())).toList();
        } finally {
            slots.release();
        }
    }

    private List<NativeIndexStore.Entry> candidates(Query query, int window, boolean hybrid) {
        if (query.method().equals("FULL_TEXT")) return index.lexical(query.dataset(), query.question(), window);
        var model = models.binding("text-embedding");
        if (model == null) throw new IllegalArgumentException("请先配置向量模型");
        if (index.vectorCount(query.dataset(), model.revision()) == 0) return List.of();
        var lexical = hybrid ? index.lexical(query.dataset(), query.question(), window) : List.<NativeIndexStore.Entry>of();
        var question = models.embed(List.of(query.question()), query.workload()).get(0);
        var semantic = index.semantic(query.dataset(), model.revision(), question, window);
        return hybrid ? fuse(lexical, semantic) : semantic;
    }

    private static List<NativeIndexStore.Entry> fuse(List<NativeIndexStore.Entry> lexical,
                                                     List<NativeIndexStore.Entry> semantic) {
        record Key(UUID document, UUID segment) {}
        var hits = new HashMap<Key, NativeIndexStore.Entry>();
        var scores = new HashMap<Key, Double>();
        // 两路分数不可直接比较。每个来源只计一次名次，相同文本来自不同文档仍分别保留。
        for (var ranking : List.of(lexical, semantic)) {
            var seen = new HashSet<Key>();
            int rank = 0;
            for (var hit : ranking) {
                var key = new Key(hit.document(), hit.segment());
                if (!seen.add(key)) continue;
                hits.putIfAbsent(key, hit);
                scores.merge(key, 1.0 / (60 + ++rank), Double::sum);
            }
        }
        return scores.keySet().stream().sorted(Comparator.<Key>comparingDouble(scores::get).reversed()
                .thenComparing(Key::document).thenComparing(Key::segment)).map(hits::get).toList();
    }

    private void checkRevision(String expected, Query query) {
        if (!expected.equals(authorize(query))) throw new IllegalArgumentException("语料版本已变化");
    }

    public String document(Document request) {
        if (request == null || request.actor() == null || request.dataset() == null || request.document() == null
                || request.revision() == null || request.revision().isBlank()) throw new IllegalArgumentException("请选择文档");
        if (!slots.tryAcquire()) throw new DirectModelClient.Busy();
        try {
            checkDocumentRevision(request);
            var parts = index.document(request.dataset(), request.document());
            if (parts.isEmpty() || parts.size() > 256) throw new IllegalArgumentException("文档不存在或没有可用正文");
            var text = new StringBuilder();
            for (String part : parts) {
                if (part == null || part.isBlank() || text.length() + part.length() > 64000) {
                    throw new IllegalArgumentException("文档分段不完整或正文超过 64000 字符");
                }
                text.append(part);
            }
            // 索引读取期间权限或数据发生改变，丢弃本次结果，不交给下游模型。
            checkDocumentRevision(request);
            return text.toString();
        } finally {
            slots.release();
        }
    }

    private void checkDocumentRevision(Document request) {
        datasets.assertReadableBatch(request.actor(), List.of(request.dataset().toString()));
        if (!request.revision().equals(corpus.documentRevision(request.dataset(), request.document(), request.actor()))) {
            throw new IllegalArgumentException("资料修订已变化");
        }
    }

    private String authorize(Query query) {
        datasets.assertReadableBatch(query.actor(), List.of(query.dataset().toString()));
        return corpus.readableRevision(query.dataset(), query.actor());
    }
}
