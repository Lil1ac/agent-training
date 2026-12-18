package com.agent.training.resource.nativeflow;

import com.agent.training.workflow.client.NodeRuntimeClient.Workload;
import com.agent.training.resource.archive.KnowledgeDocumentArchive;
import com.agent.training.resource.knowledge.KnowledgeSyncStore;
import com.agent.training.resource.knowledge.KnowledgeSyncStore.Job;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

@Slf4j
@Component
@RequiredArgsConstructor
public class NativeKnowledgeIndexer {
    private final KnowledgeSyncStore sync;
    private final KnowledgeDocumentArchive archive;
    private final NativeIndexStore index;
    private final DirectModelClient models;
    private final NativeDocumentReader documents;
    private final AtomicBoolean busy = new AtomicBoolean();
    private final java.util.concurrent.ExecutorService worker = Executors.newSingleThreadExecutor(task -> {
        var thread = new Thread(task, "knowledge-index");
        thread.setDaemon(true);
        return thread;
    });

    @Scheduled(fixedDelayString = "${knowledge.sync.interval-ms:5000}", initialDelay = 1000)
    public void schedule() {
        if (!busy.compareAndSet(false, true)) return;
        worker.execute(() -> {
            try {
                synchronizeNext();
                // 新建索引优先处理，空闲时逐批补齐升级前的分段投影。
                index.repair();
            }
            catch (RuntimeException ex) { log.warn("平台索引调度失败 cause={}", ex.getClass().getSimpleName()); }
            finally { busy.set(false); }
        });
    }

    @PreDestroy
    public void close() { worker.shutdownNow(); }

    void synchronizeNext() {
        Job job = sync.claim();
        if (job == null) return;
        try {
            if (job.deleted() || "dataset".equals(job.kind())) {
                index.publish(job, null, null, List.of());
            } else {
                build(job);
            }
        } catch (RuntimeException error) {
            log.warn("索引失败 job={}, revision={}, cause={}", job.id(), job.revision(), error.getClass().getSimpleName());
            sync.fail(job, "索引构建失败，请检查文件、分段上限和向量模型配置后重试");
        }
    }

    private void build(Job job) {
        var settings = job.payload().path("configuration");
        var content = sync.content(job);
        if (content == null) {
            var file = archive.original(job.datasetId(), job.sourceId()).orElseThrow();
            try {
                content = documents.parse(job.sourceId(), file.fileName(), file.contents());
            } catch (com.agent.training.runner.RunnerClient.Failure failure) {
                switch (failure.problem()) {
                    case CAPACITY, DISABLED, UNKNOWN -> sync.fail(job, "解析服务暂时不可用，将自动重试");
                    case DEADLINE -> sync.rejectDocument(job, "文档解析超时，请缩小文件或拆分扫描页后重新上传");
                    case INPUT_LIMIT, OUTPUT_LIMIT -> sync.rejectDocument(job, "文档或正文超出限制，请拆分文件");
                    default -> sync.rejectDocument(job, "无法提取正文，请检查格式、加密状态、页数或图片清晰度");
                }
                return;
            } catch (IllegalArgumentException invalid) {
                sync.rejectDocument(job, "正文无效、文件格式不匹配或分段超限，请检查原件");
                return;
            }
        }
        var segments = NativeDocuments.enabled(content);
        boolean semantic = switch (settings.path("indexingTechnique").asText()) {
            case "high_quality" -> true;
            case "economy" -> false;
            default -> throw new IllegalArgumentException("知识库索引方式无效");
        };
        var model = semantic ? models.binding("text-embedding") : null;
        if (semantic && (model == null || !model.id().toString().equals(settings.path("embeddingModelId").asText()))) {
            throw new IllegalArgumentException("请重新选择平台向量模型");
        }
        // 解析最多等待 80 秒，向量化最多 8 批，每批 15 秒。两者都在发布事务外执行。
        var rows = new ArrayList<NativeIndexStore.Row>();
        int dimension = -1;
        for (int start = 0; start < segments.size(); start += 32) {
            var batch = segments.subList(start, Math.min(segments.size(), start + 32));
            var vectors = semantic ? models.embed(batch.stream().map(NativeDocuments.Segment::body).toList(), Workload.INDEX) : null;
            for (int i = 0; i < batch.size(); i++) {
                var item = batch.get(i);
                byte[] encoded = semantic ? NativeRanker.encode(vectors.get(i)) : null;
                if (semantic) {
                    if (dimension != -1 && encoded.length != dimension) throw new DirectModelClient.Uncertain();
                    dimension = encoded.length;
                }
                rows.add(new NativeIndexStore.Row(item.id(), item.body(), encoded));
            }
        }
        index.publish(job, content, model == null ? null : model.revision(), rows);
    }
}
