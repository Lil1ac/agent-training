package com.agent.training.common.workflow.stream;

/** 节点事件与审计快照共用的字段。 */
public final class StreamEventType {
    private StreamEventType() {}

    public static final String NODE_STARTED = "node_started";
    public static final String NODE_FINISHED = "node_finished";
    public static final String KEY_STEPS = "steps";
    public static final String KEY_EVENT = "event";
    public static final String KEY_NODE_ID = "node_id";
    public static final String KEY_INDEX = "index";
}
