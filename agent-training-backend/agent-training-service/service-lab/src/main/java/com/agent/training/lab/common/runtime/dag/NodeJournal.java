package com.agent.training.lab.common.runtime.dag;

import com.fasterxml.jackson.databind.JsonNode;

import static com.agent.training.lab.common.runtime.dag.WorkflowDag.*;

/** 协调线程串行调用。持久层异常必须中止调度，不能让未提交的结果流入下游。 */
public interface NodeJournal {
    NodeJournal NONE = new NodeJournal() {};

    /** 只禁止继续分发，已发送的远端请求仍需观察至确认结束或超时。 */
    final class StopRequested extends RuntimeException {}

    /** 分发前占用节点，或取回本次运行已提交的输出。跨运行复用由 Checkpoint 单独控制。 */
    default Entry begin(Node node, String key) { return null; }

    /** 恢复命中时也会收到 REUSED，已有成功记录只能读取。 */
    default void commit(Node node, String key, Trace trace, JsonNode output) {}
}
