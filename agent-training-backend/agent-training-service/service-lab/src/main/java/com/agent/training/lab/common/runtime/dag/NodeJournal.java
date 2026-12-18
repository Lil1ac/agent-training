package com.agent.training.lab.common.runtime.dag;

import com.fasterxml.jackson.databind.JsonNode;

import static com.agent.training.lab.common.runtime.dag.WorkflowDag.*;

/** 协调线程串行调用。持久层异常必须中止调度，不能让未提交的结果流入下游。 */
public interface NodeJournal {
    NodeJournal NONE = new NodeJournal() {};

    /** 只禁止继续分发，已发送的远端请求仍需观察至确认结束或超时。 */
    final class StopRequested extends RuntimeException {}

    /** 分发前占用节点，或取回已确认的结果。学生试跑由持久日志核验基线，独立检索实验使用内存 Checkpoint。 */
    default Entry begin(Node node, String key) { return null; }

    /** 评测在协调线程预留配额并截取上游值，运行日志继续使用原有指纹协议。 */
    default Entry begin(Node node, String key, java.util.Map<String, JsonNode> inputs) {
        return begin(node, key);
    }

    /** 恢复命中时也会收到 REUSED，已有成功记录只能读取。 */
    default void commit(Node node, String key, Trace trace, JsonNode output) {}
}
