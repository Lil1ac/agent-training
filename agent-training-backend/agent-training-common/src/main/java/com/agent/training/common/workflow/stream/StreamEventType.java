package com.agent.training.common.workflow.stream;

/**
 * Dify 工作流 SSE 事件类型与步骤 key 常量。
 */
public final class StreamEventType {

    private StreamEventType() {}

    // === SSE 事件类型（Dify → Parser） ===
    public static final String WORKFLOW_STARTED    = "workflow_started";
    public static final String NODE_STARTED        = "node_started";
    public static final String NODE_FINISHED       = "node_finished";
    public static final String LOOP_STARTED        = "loop_started";
    public static final String LOOP_NEXT           = "loop_next";
    public static final String LOOP_COMPLETED      = "loop_completed";
    public static final String ITERATION_STARTED   = "iteration_started";
    public static final String ITERATION_NEXT      = "iteration_next";
    public static final String ITERATION_COMPLETED = "iteration_completed";
    public static final String TEXT_CHUNK          = "text_chunk";
    public static final String WORKFLOW_FINISHED   = "workflow_finished";
    public static final String ERROR               = "error";
    public static final String TTS_MESSAGE         = "tts_message";
    public static final String TTS_MESSAGE_END     = "tts_message_end";
    public static final String PING                = "ping";

    // === 聊天流特有事件 ===
    public static final String MESSAGE             = "message";
    public static final String AGENT_MESSAGE       = "agent_message";
    public static final String MESSAGE_END         = "message_end";

    // === 步骤 Map key ===
    public static final String KEY_EVENT             = "event";
    public static final String KEY_AT                = "at";
    public static final String KEY_NODE_ID           = "node_id";
    public static final String KEY_NODE_TYPE         = "node_type";
    public static final String KEY_TITLE             = "title";
    public static final String KEY_INDEX             = "index";
    public static final String KEY_STATUS            = "status";
    public static final String KEY_ELAPSED_TIME      = "elapsed_time";
    public static final String KEY_INPUTS            = "inputs";
    public static final String KEY_OUTPUTS           = "outputs";
    public static final String KEY_PROCESS_DATA      = "process_data";
    public static final String KEY_EXECUTION_METADATA = "execution_metadata";
    public static final String KEY_ERROR             = "error";
    public static final String KEY_LOOP_ID           = "loop_id";
    public static final String KEY_ITERATION_ID      = "iteration_id";
    public static final String KEY_TOTAL_STEPS       = "total_steps";
    public static final String KEY_TOTAL_TOKENS      = "total_tokens";
    public static final String KEY_STEPS             = "steps";

    // === node_type 值 ===
    public static final String NODE_TYPE_LOOP      = "loop";
    public static final String NODE_TYPE_ITERATION = "iteration";
}
