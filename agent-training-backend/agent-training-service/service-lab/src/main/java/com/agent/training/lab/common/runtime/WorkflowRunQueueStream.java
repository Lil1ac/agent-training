package com.agent.training.lab.common.runtime;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/** HTTP 连接只观察持久化事件，调度不依赖连接归属或 JVM 内存队列。 */
@Service
@RequiredArgsConstructor
@Slf4j
public class WorkflowRunQueueStream {
    private final WorkflowRunQueueStore queue;
    private final WorkflowRunStore runs;
    private final WorkflowRunStopService stops;
    private final ObjectMapper mapper;

    public boolean manages(WorkflowRun run) { return queue.manages(run.id()); }
    public boolean hasPending(java.util.UUID userId) { return queue.hasPending(userId); }

    public Flux<ServerSentEvent<String>> observe(WorkflowRun run) {
        return Flux.defer(() -> {
            var cursor = new Cursor(run);
            return Flux.interval(Duration.ZERO,Duration.ofMillis(250))
                    .onBackpressureDrop()
                    .concatMap(tick -> Mono.fromCallable(cursor::read).subscribeOn(Schedulers.boundedElastic()),1)
                    .takeUntil(Batch::done).concatMapIterable(Batch::events);
        }).doOnCancel(() -> Mono.fromRunnable(() -> stops.onDisconnect(run))
                .subscribeOn(Schedulers.boundedElastic()).subscribe(ignored -> {},
                        error -> log.warn("排队连接断开后停止待重试 runId={}",run.id())));
    }

    private record Batch(List<ServerSentEvent<String>> events, boolean done) {}

    private final class Cursor {
        private final WorkflowRun run;
        private long after;
        private WorkflowRun.Status lastStatus;
        private Cursor(WorkflowRun run) { this.run=run; }
        private Batch read() {
            WorkflowRun current = runs.find(run.id(),run.userId(),run.mode());
            var result = new ArrayList<ServerSentEvent<String>>();
            if (current.status()!=lastStatus) {
                var receipt=mapper.createObjectNode().put("event","run_receipt");
                receipt.set("data",mapper.valueToTree(current.receipt()));
                result.add(ServerSentEvent.builder(receipt.toString()).event("run_receipt").build());
                lastStatus=current.status();
            }
            var events=queue.eventsAfter(run.id(),after);
            for (var event:events) {
                result.add(ServerSentEvent.builder(event.data()).id(Long.toString(event.id())).event(event.type()).build());
                after=event.id();
            }
            // 先读完先前事件，再发送运行单终态；终态不重复写入中继表。
            if (events.size()<128 && current.terminalEvent()!=null) {
                var terminal=ServerSentEvent.builder(current.terminalEvent());
                try {
                    if ("error".equals(mapper.readTree(current.terminalEvent()).path("event").asText())) terminal.event("error");
                } catch (java.io.IOException invalid) { throw new IllegalStateException("Invalid stored terminal event",invalid); }
                result.add(terminal.build());
                return new Batch(result,true);
            }
            if (events.size()<128 && current.status()==WorkflowRun.Status.UNKNOWN) {
                result.add(ServerSentEvent.builder("{\"event\":\"error\",\"code\":\"run_result_unknown\",\"message\":\"未确认引擎终态，请查询原运行单\"}").event("error").build());
                return new Batch(result,true);
            }
            if (result.isEmpty()) result.add(ServerSentEvent.<String>builder().comment("queue heartbeat").build());
            return new Batch(result,false);
        }
    }
}
