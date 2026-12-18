package com.agent.training.lab.common.runtime.dag;

import com.fasterxml.jackson.databind.JsonNode;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

import static com.agent.training.lab.common.runtime.dag.WorkflowDag.*;

/** 单个协调者修改依赖计数。工作线程只持有声明过的输入副本，完成先后不影响变量绑定顺序。 */
final class DagRun {
    private final List<Node> order;
    private final ExecutorCompletionService<JsonNode> completions;
    private final Map<String, Entry> previous;
    private final NodeJournal journal;
    private final Map<String, List<Node>> successors = new HashMap<>();
    private final Map<String, Integer> remaining = new HashMap<>();
    private final ArrayDeque<Node> ready = new ArrayDeque<>();
    private final Map<Future<JsonNode>, Attempt> running = new HashMap<>();
    private final Map<String, Trace> traces = new HashMap<>();
    private final Map<String, JsonNode> outputs = new HashMap<>();
    private final Map<String, Entry> saved = new HashMap<>();
    private final boolean failFast;
    private boolean stopped;

    private record Attempt(Node node, String key, long start) {}

    DagRun(List<Node> order, Executor executor, Map<String, Entry> previous, NodeJournal journal, boolean failFast) {
        this.failFast = failFast;
        this.order = order;
        this.previous = previous;
        this.journal = journal;
        this.completions = new ExecutorCompletionService<>(executor);
        for (var node : order) {
            remaining.put(node.id(), node.dependencies().size());
            if (node.dependencies().isEmpty()) ready.add(node);
            for (var id : node.dependencies()) successors.computeIfAbsent(id, ignored -> new ArrayList<>()).add(node);
        }
    }

    Result run(String scope, Duration budget) {
        long deadline = System.nanoTime() + budget.toNanos();
        try {
            while (!ready.isEmpty() || !running.isEmpty()) {
                // 限制单张图同时占用的线程数，宽图按就绪顺序补位。
                while (!stopped && running.size() < 4 && !ready.isEmpty() && deadline - System.nanoTime() > 0) {
                    try {
                        submit(ready.remove(), deadline);
                    } catch (NodeJournal.StopRequested stop) {
                        stopped = true;
                    }
                }
                if (running.isEmpty()) break;
                var completed = completions.poll(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
                // poll(0) 仍可能拿到已经入队的迟到结果。超过预算后不得发布或缓存该产物。
                if (completed == null || deadline - System.nanoTime() <= 0) break;
                var attempt = running.remove(completed);
                try {
                    JsonNode value = completed.get();
                    finish(attempt, value == null ? Status.FAILED : Status.EXECUTED, value);
                } catch (ExecutionException failure) {
                    if (failure.getCause() instanceof NodeFailure known) {
                        finish(attempt, known.status(), null, known.problem(), known.line());
                    } else finish(attempt, Status.UNKNOWN, null);
                }
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } finally {
            // 本地中断无法证明远端停止。超时只保留已确认产物，迟到结果不会写进后续分叉。
            running.keySet().forEach(future -> future.cancel(true));
        }
        // 若日志本身抛错，异常直接向上传递，失去租约的协调者不再尝试写任何节点。
        running.values().forEach(attempt -> finish(attempt, Status.UNKNOWN, null));
        var ordered = new LinkedHashMap<String, Trace>();
        for (var node : order) ordered.put(node.id(), traces.getOrDefault(node.id(), new Trace(Status.BLOCKED, 0)));
        return new Result(ordered, new Checkpoint(scope, saved), outputs);
    }

    private void submit(Node node, long deadline) {
        var inputs = new LinkedHashMap<String, JsonNode>();
        for (var id : node.dependencies()) {
            var value = outputs.get(id);
            if (value != null) inputs.put(id, value.deepCopy());
        }
        // 跳过是一个确定的控制决策。它释放汇合点的等待，但不产生值、占用线程或伪造节点调用。
        if (!node.enabled().test(java.util.Collections.unmodifiableMap(inputs))) {
            traces.put(node.id(), new Trace(Status.SKIPPED, 0));
            release(node);
            return;
        }
        var key = new ArrayList<>(List.of(node.id(), node.revision()));
        key.addAll(node.dependencies());
        var attempt = new Attempt(node, fingerprint(key.toArray(String[]::new)), System.nanoTime());
        // 无画布位置的入口和屏障只做纯运算，恢复时从已提交的子节点结果重建。
        var restored = node.location() == null ? null : journal.begin(node, attempt.key(), java.util.Collections.unmodifiableMap(inputs));
        if (restored != null) {
            if (!restored.fingerprint().equals(attempt.key())) throw new IllegalStateException("恢复节点版本不匹配");
            finish(attempt, Status.REUSED, restored.output());
            return;
        }
        var cached = previous.get(node.id());
        // 必须所有上游都复用了旧产物。上游即使恰好生成同文，也不视为同一次采样。
        if (node.reusable() && cached != null && cached.fingerprint().equals(attempt.key())
                && node.dependencies().stream().allMatch(id -> traces.get(id).status() == Status.REUSED)) {
            finish(attempt, Status.REUSED, cached.output());
            return;
        }
        try {
            var future = completions.submit(() -> {
                if (deadline - System.nanoTime() <= 0 || Thread.currentThread().isInterrupted()) {
                    throw new NodeFailure(Status.UNKNOWN);
                }
                return node.action().invoke(java.util.Collections.unmodifiableMap(inputs));
            });
            running.put(future, attempt);
        } catch (RejectedExecutionException full) {
            finish(attempt, Status.BUSY, null);
        }
    }

    private void finish(Attempt attempt, Status status, JsonNode output) {
        finish(attempt, status, output, null, 0);
    }

    private void finish(Attempt attempt, Status status, JsonNode output, Problem problem, int line) {
        var node = attempt.node();
        var trace = new Trace(status, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - attempt.start()), problem, line);
        if (node.location() != null) journal.commit(node, attempt.key(), trace, output == null ? null : output.deepCopy());
        traces.put(node.id(), trace);
        if (!status.succeeded()) {
            // 正式图首个失败后只收尾在途操作。对照试验仍允许独立分支完成，以便下次复用。
            if (failFast) stopped = true;
            return;
        }
        outputs.put(node.id(), output.deepCopy());
        if (node.reusable()) saved.put(node.id(), new Entry(attempt.key(), output));
        release(node);
    }

    private void release(Node node) {
        for (var next : successors.getOrDefault(node.id(), List.of())) {
            if (remaining.compute(next.id(), (ignored, count) -> count - 1) == 0) ready.add(next);
        }
    }
}
