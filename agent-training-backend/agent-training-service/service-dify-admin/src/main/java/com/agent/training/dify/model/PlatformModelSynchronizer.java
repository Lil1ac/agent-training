package com.agent.training.dify.model;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import jakarta.annotation.PreDestroy;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicBoolean;

/** 只有本地已提交的配置才会被领取，进程退出后租约到期可继续重试。 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PlatformModelSynchronizer {
    private final PlatformModelStore store;
    private final ModelCredentialCipher cipher;
    private final DifyModelRuntimeClient runtime;
    private final ObjectMapper json;
    private final AtomicBoolean busy = new AtomicBoolean();
    private final ExecutorService worker = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "platform-model-sync");
        thread.setDaemon(true);
        return thread;
    });

    @Scheduled(fixedDelayString = "${models.sync-interval-ms:5000}", initialDelay = 5000)
    public void schedule() {
        // 插件校验可持续数十秒，不能阻塞停止运行、审计补偿等共享调度任务。
        if (!busy.compareAndSet(false, true)) return;
        worker.execute(() -> {
            try { synchronizeNext(); }
            catch (RuntimeException ex) { log.warn("模型同步调度失败 cause={}", ex.getClass().getSimpleName()); }
            finally { busy.set(false); }
        });
    }

    @PreDestroy
    public void close() { worker.shutdownNow(); }

    public void synchronizeNext() {
        PlatformModelStore.SyncWork work = store.claim();
        if (work == null) return;
        try {
            var payload = json.createObjectNode().put("provider", work.provider().provider()).put("revision", work.provider().revision());
            var credentials = payload.putArray("credentials");
            for (var saved : work.credentials()) {
                var entry = credentials.addObject().put("id", saved.id().toString()).put("model_type", saved.modelType())
                        .put("model", saved.modelName()).put("active", saved.active()).put("deleted", saved.deleted());
                if (!saved.deleted()) entry.set("credentials", json.readTree(cipher.decrypt(saved.id(), saved.encryptedCredentials())));
            }
            var response = runtime.synchronize(work.provider().id(), payload);
            if (response == null || response.path("revision").asLong(-1) != work.provider().revision()) {
                throw new IllegalStateException("Unexpected model sync revision");
            }
            store.finish(work, PlatformModelRegistry.safeModels(response.path("models")), null);
        } catch (Exception ex) {
            // HTTP 请求与插件异常可能携带密钥，日志只保留平台标识和异常类型。
            log.warn("模型副本同步失败 providerId={}, revision={}, cause={}", work.provider().id(),
                    work.provider().revision(), ex.getClass().getSimpleName());
            String error = "运行副本同步失败，将自动重试；请检查 Dify 扩展、网络和平台加密密钥";
            if (ex instanceof WebClientResponseException http && http.getStatusCode().value() == 400) {
                error = "Dify 校验未通过，请检查模型名称、凭据和供应商插件后重试";
            }
            store.finish(work, null, error);
        }
    }
}
