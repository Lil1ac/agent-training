package com.agent.training.lab.common.runtime.student;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.lab.common.runtime.WorkflowRunQueueProperties;
import com.agent.training.lab.common.runtime.dag.WorkflowDag;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import reactor.core.scheduler.Schedulers;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static com.agent.training.lab.common.runtime.WorkflowRun.Status.*;
import static com.agent.training.lab.common.runtime.student.StudentRunStore.*;

/** 直达与排队请求共用一个持久化协调器。调度线程只领取和续约，节点池负责外部调用。 */
@Slf4j
@Component
@RequiredArgsConstructor
public class StudentRunWorker {
    private final StudentRunStore store;
    private final StudentWorkflowEngine engine;
    private final ObjectMapper json;
    private final WorkflowRunQueueProperties settings;
    private final MeterRegistry metrics;
    private final Map<UUID, Claim> active = new ConcurrentHashMap<>();
    private volatile boolean closing;

    @Scheduled(fixedDelay = 250)
    public void poll() {
        while (!closing && active.size() < settings.getMaxActive()) {
            var claim = store.claim();
            if (claim == null) break;
            active.put(claim.token(), claim);
            Schedulers.boundedElastic().schedule(() -> {
                try {
                    execute(claim);
                } catch (LeaseLost lost) {
                    metrics.counter("lab.dag.lease.lost").increment();
                } catch (RuntimeException failure) {
                    // 若日志写入本身失败，禁止旧执行者补写终态。由下一次领取核对最后一个已提交事件。
                    log.warn("Java 工作流等待恢复 runId={}, cause={}", claim.run().id(), failure.getClass().getSimpleName());
                } finally {
                    active.remove(claim.token());
                }
            });
        }
    }

    @Scheduled(fixedDelay = 5000)
    public void renew() {
        if (closing) return;
        for (var claim : active.values()) {
            if (!store.renew(claim)) active.remove(claim.token());
        }
    }

    void execute(Claim claim) {
        boolean stopped = store.stopRequested(claim);
        if (claim.attempt() > 1) metrics.counter("lab.dag.recovery").increment();
        var journal = new StudentNodeJournal(store, claim, null, json);
        if (journal.outcomeUnknown()) {
            uncertain(claim);
            return;
        }
        try {
            journal.start();
            if (journal.failed()) {
                journal.finish(FAILED, null, "已有节点执行失败");
                return;
            }
            if (stopped) {
                journal.finish(STOPPED, null, null);
                return;
            }
            if (claim.remaining().isZero() || claim.attempt() > 4) {
                journal.finish(FAILED, null, "工作流已超过执行或恢复预算");
                return;
            }
            var actor = claim.run().userId();
            var prepared = claim.chat().active()
                    ? engine.prepare(actor, claim.graph(), claim.inputs(), true, store.messages(claim))
                    : engine.prepare(actor, claim.graph(), claim.inputs());
            if (!prepared.bindings().equals(claim.bindings())) {
                journal.finish(FAILED, null, "模型、知识库或执行环境版本已经变化，请重新运行");
                return;
            }
            journal.bind(prepared.plan());
            var result = engine.execute(actor, prepared, claim.run().id().toString(), claim.remaining(), journal);
            if (journal.reused() > 0) metrics.counter("lab.dag.nodes.reused").increment(journal.reused());
            if (journal.restored() > 0) metrics.counter("lab.dag.nodes.restored").increment(journal.restored());
            if (journal.outcomeUnknown()) {
                uncertain(claim);
            } else if (journal.failed() || result.nodes().values().stream().anyMatch(node -> switch (node.status()) {
                case FAILED, UNSUPPORTED, BUSY -> true;
                default -> false;
            })) {
                var error = result.nodes().values().stream().anyMatch(t -> t.status() == WorkflowDag.Status.BUSY)
                        ? "运行端容量已满，请稍后重试" : result.nodes().values().stream()
                        .filter(t -> t.problem() != null).map(WorkflowDag.Trace::hint).findFirst()
                        .orElse("工作流节点执行失败，请检查节点记录");
                journal.finish(FAILED, null, error);
            } else if (store.stopRequested(claim)) {
                journal.finish(STOPPED, null, null);
            } else if (result.output(prepared.plan().endId()) == null) {
                journal.finish(FAILED, null, "工作流超过执行时限");
            } else {
                engine.verify(actor, prepared);
                journal.finish(SUCCEEDED, result.output(prepared.plan().endId()), null);
            }
        } catch (EventLimit limit) {
            if (journal.outcomeUnknown()) uncertain(claim);
            else journal.finish(FAILED, null, "运行事件超过中继上限");
        } catch (BusinessException | IllegalArgumentException invalid) {
            if (journal.outcomeUnknown()) uncertain(claim);
            else journal.finish(FAILED, null, "工作流配置、资源权限或版本已变化，请重新检查");
        }
    }

    private void uncertain(Claim claim) {
        store.unknown(claim);
        metrics.counter("lab.dag.unknown").increment();
    }

    @PreDestroy
    public void close() { closing = true; }
}
