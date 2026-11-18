package com.agent.training.lab.common.runtime;

import com.agent.training.lab.common.console.LabWorkflowExecutionService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

/** 多实例竞争短事务领取；事务返回之后才执行任何 Dify 网络请求。 */
@Component
@RequiredArgsConstructor
@Slf4j
public class WorkflowRunQueueDispatcher {
    private final WorkflowRunQueueStore queue;
    private final WorkflowRunQueueProperties settings;
    private final WorkflowRunStore runs;
    private final LabWorkflowExecutionService execution;
    private final WorkflowRunStopService stops;
    private final ObjectMapper mapper;
    private final WorkflowModelQuota modelQuota;

    @Scheduled(fixedDelayString="${workflow.run.queue.relay-cleanup-ms:60000}")
    public void pruneRelay() { if (queue.enabled()) queue.pruneRelay(); }

    @Scheduled(fixedDelayString="${workflow.run.queue.poll-ms:200}")
    public void tick() {
        if (!queue.enabled()) return;
        for (int i=0;i<settings.getMaxActive();i++) {
            var claim=queue.claim();
            if (claim==null) break;
            Mono.fromRunnable(() -> dispatch(claim)).subscribeOn(Schedulers.boundedElastic())
                    .subscribe(ignored -> {},error -> uncertain(claim,error));
        }
    }

    private void dispatch(WorkflowRunQueueStore.Claim claim) {
        long waitMillis = modelQuota.waitMillis(claim.run().id(), claim.graph());
        if (waitMillis > 0) {
            queue.deferForQuota(claim, waitMillis);
            return;
        }
        if (!queue.beginDispatch(claim)) return;
        var run=runs.find(claim.run().id(),claim.run().userId(),claim.run().mode());
        var payload=claim.payload();
        execution.runClaimedStream(run,payload.appMode(),claim.graph(),payload.request(),payload.traceInputs(),
                () -> queue.capacityRejected(claim))
                .doOnNext(event -> {
                    if (event.data()==null || event.data().isBlank()) return;
                    try {
                        String type=mapper.readTree(event.data()).path("event").asText();
                        // 回执和终态由运行单提供，防止末帧提交窗口造成重复终态。
                        if (!type.equals("run_receipt") && !type.equals("workflow_finished") && !type.equals("error")) queue.appendEvent(claim,event);
                    } catch (java.io.IOException error) { throw new IllegalStateException("Invalid queued SSE",error); }
                }).subscribe(ignored -> {}, error -> uncertain(claim,error));
    }

    private void uncertain(WorkflowRunQueueStore.Claim claim,Throwable error) {
        log.warn("排队执行待核对 runId={}, cause={}",claim.run().id(),error.getClass().getSimpleName());
        try {
            if (queue.markUncertain(claim)) stops.onDisconnect(claim.run());
        } catch (Exception unavailable) {
            // 数据库恢复后由原有超期核对收敛；此处绝不重新执行。
            log.warn("无法即时核对排队运行 runId={}",claim.run().id());
        }
    }
}
