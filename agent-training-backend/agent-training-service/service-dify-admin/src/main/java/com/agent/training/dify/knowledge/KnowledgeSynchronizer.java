package com.agent.training.dify.knowledge;

import com.agent.training.dify.archive.KnowledgeDocumentArchive;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;

import java.security.MessageDigest;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicBoolean;

/** 文件落库后才异步发送；任务领取、完成确认与远端请求分别执行。 */
@Component
@RequiredArgsConstructor
@Slf4j
public class KnowledgeSynchronizer {
    private final KnowledgeSyncStore store;
    private final KnowledgeDocumentArchive archive;
    private final DifyKnowledgeRuntimeClient runtime;
    private final ObjectMapper json;
    private final AtomicBoolean busy = new AtomicBoolean();
    private final ExecutorService worker = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "knowledge-copy-sync");
        thread.setDaemon(true);
        return thread;
    });

    @Scheduled(fixedDelayString = "${knowledge.sync.interval-ms:5000}", initialDelay = 5000)
    public void schedule() {
        if (!busy.compareAndSet(false, true)) return;
        worker.execute(() -> {
            try { synchronizeNext(); }
            catch (RuntimeException ex) { log.warn("知识同步调度失败 cause={}", ex.getClass().getSimpleName()); }
            finally { busy.set(false); }
        });
    }

    @PreDestroy
    public void close() { worker.shutdownNow(); }

    public void synchronizeNext() {
        var job = store.claim();
        if (job == null) return;
        try {
            JsonNode response;
            if (job.status().equals("INDEXING") && !job.deleted()) {
                response = runtime.status(job);
            } else {
                var payload = json.createObjectNode().put("revision", job.revision()).put("deleted", job.deleted());
                payload.put("generation", job.payload().path("generation").asLong(1));
                if (!job.deleted()) {
                    if (job.kind().equals("dataset")) payload.set("configuration", job.payload().path("configuration"));
                    else {
                        var original = archive.original(job.datasetId(), job.sourceId()).orElseThrow();
                        payload.set("configuration", job.payload().path("configuration"));
                        payload.put("filename", original.fileName());
                        payload.put("mime_type", job.payload().path("mime_type").asText());
                        payload.put("sha256", HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(original.contents())));
                        payload.put("content", Base64.getEncoder().encodeToString(original.contents()));
                        var savedContent = store.content(job);
                        if (savedContent != null) payload.set("platform_content", savedContent);
                    }
                }
                response = runtime.synchronize(job, payload);
            }
            String status = response == null ? "" : response.path("status").asText();
            if (!Set.of("READY", "INDEXING", "FAILED", "DELETED").contains(status)
                    || response.path("runtime_id").asText().isBlank()
                    || job.deleted() != status.equals("DELETED")) throw new IllegalStateException("Invalid knowledge receipt");
            // 正文/分段回收独立于索引成败，204 表示 Dify 尚未产出结果。
            // 保存仍受任务租约与版本校验，迟到的解析结果不能覆盖删除/重建后的版本。
            JsonNode parsed = job.kind().equals("document") && !job.deleted() && store.content(job) == null
                    ? runtime.content(job) : null;
            if (job.kind().equals("document") && status.equals("READY") && store.content(job) == null
                    && (parsed == null || "EXTRACTED".equals(parsed.path("stage").asText()))) {
                throw new IllegalStateException("Parsed content missing");
            }
            store.finishWithContent(job, response.path("runtime_id").asText(), status,
                    status.equals("FAILED") ? "解析或索引失败，原件和已回存内容已保留，请检查配置后重试" : null, parsed);
        } catch (Exception ex) {
            if (ex instanceof HttpStatusCodeException http && http.getStatusCode().value() == 409) {
                store.finish(job, null, job.deleted() ? "DELETING" : job.status(), null);
                return;
            }
            // Dify 错误可能包含原文、模型凭据；不记录响应体或异常堆栈。
            // 只记录异常类型和根因类型，既能区分网络/解析问题，也不泄漏远端响应正文。
            Throwable rootCause = org.springframework.core.NestedExceptionUtils.getMostSpecificCause(ex);
            log.warn("知识副本同步失败 jobId={}, revision={}, cause={}, rootCause={}",
                    job.id(), job.revision(), ex.getClass().getSimpleName(), rootCause.getClass().getSimpleName());
            store.finish(job, null, "FAILED", "同步失败，平台资料已保留；请检查 Dify 扩展、worker 和模型配置后重试");
        }
    }
}
