package com.agent.training.lab.common.runtime.dag;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.TextNode;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static com.agent.training.lab.common.runtime.dag.WorkflowDag.*;
import static org.assertj.core.api.Assertions.*;

class NodeJournalTest {
    @Test
    void commitsBeforeUnlockingChildrenAndRestoresNonForkableAnswerOnlyWithinTheSameRun() {
        var calls = new AtomicInteger();
        var history = new ArrayList<String>();
        var dag = new WorkflowDag(List.of(
                new Node("llm", "v1", List.of(), false, inputs -> TextNode.valueOf("a" + calls.incrementAndGet())),
                new Node("end", "v1", List.of("llm"), true, inputs -> inputs.get("llm"))));
        var stored = new java.util.HashMap<String, Entry>();
        var journal = new NodeJournal() {
            public Entry begin(Node node, String key) {
                history.add("begin " + node.id());
                return stored.get(node.id());
            }

            public void commit(Node node, String key, Trace trace, JsonNode output) {
                history.add("commit " + node.id());
                if (node.id().equals("end")) throw new IllegalStateException("lease lost");
                stored.put(node.id(), new Entry(key, output));
            }
        };
        assertThatThrownBy(() -> dag.run(Runnable::run, "run", null, Duration.ofSeconds(1), journal))
                .hasMessage("lease lost");
        assertThat(history).containsExactly("begin llm", "commit llm", "begin end", "commit end");
        var resumed = dag.run(Runnable::run, "run", null, Duration.ofSeconds(1), new NodeJournal() {
            public Entry begin(Node node, String key) { return stored.get(node.id()); }
        });
        assertThat(resumed.output("end").asText()).isEqualTo("a1");
        assertThat(resumed.checkpoint().entries()).doesNotContainKey("llm");
        assertThat(calls).hasValue(1);
        var fork = dag.run(Runnable::run, "run", resumed.checkpoint(), Duration.ofSeconds(1));
        assertThat(fork.output("end").asText()).isEqualTo("a2");
    }

    @Test
    void lostFenceOrMismatchedRevisionPreventsAnyDownstreamCall() {
        var calls = new AtomicInteger();
        var dag = new WorkflowDag(List.of(
                new Node("read", "1", List.of(), true, inputs -> TextNode.valueOf("a")),
                new Node("model", "1", List.of("read"), false, inputs -> TextNode.valueOf("" + calls.incrementAndGet()))));
        assertThatThrownBy(() -> dag.run(Runnable::run, "r", null, Duration.ofSeconds(1), new NodeJournal() {
            public void commit(Node node, String key, Trace trace, JsonNode output) {
                throw new IllegalStateException("rollback");
            }
        })).hasMessage("rollback");
        assertThatThrownBy(() -> dag.run(Runnable::run, "r", null, Duration.ofSeconds(1), new NodeJournal() {
            public Entry begin(Node node, String key) { return new Entry("stale", TextNode.valueOf("bad")); }
        })).isInstanceOf(IllegalStateException.class);
        assertThat(calls).hasValue(0);
    }
}
