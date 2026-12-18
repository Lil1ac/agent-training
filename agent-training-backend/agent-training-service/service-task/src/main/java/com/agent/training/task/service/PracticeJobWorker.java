package com.agent.training.task.service;

import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;

/** 两个有界执行槽。只在有空位时领取，不让已领任务在 JVM 本地队列里耗尽租约。 */
@Component
@ConditionalOnProperty(name = "practice.authoring.worker-enabled", matchIfMissing = true)
@RequiredArgsConstructor
@Slf4j
class PracticeJobWorker {
    private final PracticeJobRunner runner;
    private final Semaphore slots = new Semaphore(2);
    private final java.util.concurrent.ExecutorService pool = Executors.newFixedThreadPool(2,
            task -> new Thread(task, "practice-authoring"));
    private final AtomicBoolean unavailable = new AtomicBoolean();

    @Scheduled(fixedDelayString = "${practice.authoring.poll-ms:1000}", initialDelay = 2000)
    void tick() {
        if (pool.isShutdown() || !slots.tryAcquire()) return;
        pool.execute(() -> {
            try {
                runner.runNext();
                unavailable.set(false);
            } catch (RuntimeException failure) {
                if (unavailable.compareAndSet(false, true)) {
                    log.warn("后台试评队列暂不可用，请核对数据库迁移和权限。error={}", failure.getClass().getSimpleName());
                }
            } finally {
                slots.release();
            }
        });
    }

    @PreDestroy
    void close() {
        pool.shutdown();
    }
}
