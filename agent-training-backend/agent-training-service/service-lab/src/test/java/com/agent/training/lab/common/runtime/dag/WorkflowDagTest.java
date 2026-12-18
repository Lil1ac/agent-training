package com.agent.training.lab.common.runtime.dag;

import com.fasterxml.jackson.databind.node.TextNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.*;

class WorkflowDagTest {
    private final ExecutorService pool = Executors.newFixedThreadPool(2);

    @AfterEach
    void stop() {
        pool.shutdownNow();
    }

    @Test
    void parallelBranchesJoinOnceInDeclaredOrderAndForkOnlyRecomputesAffectedNodes() {
        var barrier = new CyclicBarrier(2);
        var firstCalls = new AtomicInteger();
        var joins = new AtomicInteger();
        var lexical = new WorkflowDag.Node("lexical", "k3", List.of(), true, inputs -> {
            if (firstCalls.incrementAndGet() == 1) barrier.await(2, TimeUnit.SECONDS);
            return TextNode.valueOf("词");
        });
        var semantic = new WorkflowDag.Node("semantic", "k2", List.of(), true, inputs -> {
            barrier.await(2, TimeUnit.SECONDS);
            return TextNode.valueOf("向");
        });
        var merge = new WorkflowDag.Node("fusion", "v1", List.of("semantic", "lexical"), true, inputs -> {
            joins.incrementAndGet();
            return TextNode.valueOf(inputs.get("semantic").asText() + inputs.get("lexical").asText());
        });
        var initial = new WorkflowDag(List.of(merge, lexical, semantic))
                .run(pool, "teacher/dataset/rev", null, Duration.ofSeconds(4));
        assertThat(initial.output("fusion").asText()).isEqualTo("向词");
        assertThat(joins).hasValue(1);
        var changed = new WorkflowDag.Node("semantic", "k4", List.of(), true, inputs -> TextNode.valueOf("新"));
        var fork = new WorkflowDag(List.of(changed, merge, lexical))
                .run(pool, "teacher/dataset/rev", initial.checkpoint(), Duration.ofSeconds(3));
        assertThat(fork.output("fusion").asText()).isEqualTo("新词");
        assertThat(initial.output("fusion").asText()).isEqualTo("向词");
        assertThat(firstCalls).hasValue(1);
        assertThat(joins).hasValue(2);
        assertThat(fork.nodes().get("lexical").status()).isEqualTo(WorkflowDag.Status.REUSED);
    }

    @Test
    void invalidGraphCannotStartEvenAnIndependentBranch() {
        var root = new WorkflowDag.Node("root", "1", List.of(), true, in -> fail("不能调用"));
        var a = new WorkflowDag.Node("a", "1", List.of("b"), true, in -> null);
        var b = new WorkflowDag.Node("b", "1", List.of("a"), true, in -> null);
        assertThatThrownBy(() -> new WorkflowDag(List.of(root, a, b))).hasMessageContaining("环");
        assertThatThrownBy(() -> new WorkflowDag(List.of(root, root))).hasMessageContaining("重复");
        assertThatThrownBy(() -> new WorkflowDag(List.of(root, a))).hasMessageContaining("缺失");
    }

    @Test
    void isolatedSnapshotCannotBeMutatedByConsumerOrAParallelSibling() {
        var json = new com.fasterxml.jackson.databind.ObjectMapper();
        var root = new WorkflowDag.Node("root", "1", List.of(), true, in -> json.createObjectNode().put("v", "safe"));
        var change = new WorkflowDag.Node("change", "1", List.of("root"), false, in -> {
            ((com.fasterxml.jackson.databind.node.ObjectNode) in.get("root")).put("v", "mutated");
            return in.get("root");
        });
        var run = new WorkflowDag(List.of(root, change)).run(pool, "user", null, Duration.ofSeconds(2));
        assertThat(run.output("root").path("v").asText()).isEqualTo("safe");
        ((com.fasterxml.jackson.databind.node.ObjectNode) run.outputs().get("root")).put("v", "external");
        assertThat(run.output("root").path("v").asText()).isEqualTo("safe");
    }

    @Test
    void failedBranchDoesNotCancelIndependentWorkOrMakeTheJoinRunnable() {
        var failOnce = new AtomicInteger();
        var ok = new WorkflowDag.Node("a", "1", List.of(), true, in -> TextNode.valueOf("ok"));
        var busy = new WorkflowDag.Node("b", "1", List.of(), true, in -> {
            if (failOnce.incrementAndGet() == 1) throw new WorkflowDag.NodeFailure(WorkflowDag.Status.BUSY);
            return TextNode.valueOf("ready");
        });
        var calls = new AtomicInteger();
        var model = new WorkflowDag.Node("model", "1", List.of("a", "b"), false,
                in -> TextNode.valueOf("sample" + calls.incrementAndGet()));
        var graph = new WorkflowDag(List.of(ok, busy, model));
        var first = graph.run(pool, "rev1", null, Duration.ofSeconds(2));
        assertThat(first.nodes().get("b").status()).isEqualTo(WorkflowDag.Status.BUSY);
        assertThat(first.nodes().get("model").status()).isEqualTo(WorkflowDag.Status.BLOCKED);
        assertThat(calls).hasValue(0);
        var next = graph.run(pool, "rev1", first.checkpoint(), Duration.ofSeconds(2));
        assertThat(next.nodes().get("a").status()).isEqualTo(WorkflowDag.Status.REUSED);
        assertThat(next.output("model").asText()).isEqualTo("sample1");
        var sample = graph.run(pool, "rev1", next.checkpoint(), Duration.ofSeconds(2));
        assertThat(sample.output("model").asText()).isEqualTo("sample2");
        var other = graph.run(pool, "rev2", next.checkpoint(), Duration.ofSeconds(2));
        assertThat(other.nodes().values()).allMatch(t -> t.status() == WorkflowDag.Status.EXECUTED);
    }

    @Test
    void resultsCompletedAfterTheDeadlineAreNeverReusableEvenForAnInlineExecutor() {
        var graph = new WorkflowDag(List.of(new WorkflowDag.Node("slow", "v1", List.of(), true, inputs -> {
            Thread.sleep(50);
            return TextNode.valueOf("迟到结果");
        })));
        var result = graph.run(Runnable::run, "deadline", null, Duration.ofMillis(20));
        assertThat(result.nodes().get("slow").status()).isEqualTo(WorkflowDag.Status.UNKNOWN);
        assertThat(result.checkpoint().entries()).isEmpty();
    }

    @Test
    void timeoutDoesNotPretendTheRemoteInvocationWasStopped() {
        var gate = new CountDownLatch(1);
        var slow = new WorkflowDag.Node("slow", "1", List.of(), true, in -> {
            gate.await(3, TimeUnit.SECONDS);
            return TextNode.valueOf("late");
        });
        var run = new WorkflowDag(List.of(slow)).run(pool, "a", null, Duration.ofMillis(90));
        gate.countDown();
        assertThat(run.nodes().get("slow").status()).isEqualTo(WorkflowDag.Status.UNKNOWN);
        assertThat(run.checkpoint().entries()).isEmpty();
    }

    @Test void pairedFanOut() throws Exception {
        var one = Executors.newSingleThreadExecutor();
        var four = Executors.newFixedThreadPool(4);
        var json = new com.fasterxml.jackson.databind.ObjectMapper();
        int pairs = Integer.getInteger("agent.study.pairs", 1);
        var results = json.createArrayNode();
        var calls = new AtomicInteger();
        try {
            var nodes = new java.util.ArrayList<WorkflowDag.Node>();
            var names = List.of("甲", "乙", "丙", "丁");
            for (String name : names) nodes.add(new WorkflowDag.Node(name, "1", List.of(), false, inputs -> {
                calls.incrementAndGet();
                if (pairs > 1) Thread.sleep(25);
                return TextNode.valueOf(name);
            }));
            nodes.add(new WorkflowDag.Node("join", "1", names, false, inputs ->
                    TextNode.valueOf(String.join("", inputs.keySet()))));
            var dag = new WorkflowDag(nodes);
            for (int i = pairs == 1 ? 0 : -1; i < pairs; i++) {
                var sample = json.createObjectNode();
                for (var executor : i % 2 == 0 ? List.of(one, four) : List.of(four, one)) {
                    calls.set(0);
                    long start = System.nanoTime();
                    var result = dag.run(executor, "isolated", null, Duration.ofSeconds(5));
                    long elapsed = TimeUnit.NANOSECONDS.toMicros(System.nanoTime() - start);
                    assertThat(result.output("join").asText()).isEqualTo("甲乙丙丁");
                    assertThat(calls).hasValue(4);
                    sample.put(executor == one ? "serialUs" : "parallelUs", elapsed);
                }
                if (i >= 0) results.add(sample);
            }
            if (pairs > 1) json.writerWithDefaultPrettyPrinter().writeValue(
                    java.nio.file.Path.of(System.getenv().getOrDefault("AGENT_STUDY_DIR", "target"),
                            "fan-out.json").toFile(), results);
        } finally {
            one.shutdownNow();
            four.shutdownNow();
        }
    }
}
