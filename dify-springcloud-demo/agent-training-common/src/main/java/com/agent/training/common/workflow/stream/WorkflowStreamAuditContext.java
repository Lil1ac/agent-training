package com.agent.training.common.workflow.stream;

import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Dify 工作流流式运行时的审计上下文。
 * 在 doOnNext 中收集 runId、outputs、steps 等，在 doOnComplete 中用于构建审计记录并落库。
 * 标准演练与自由实验共用。
 */
public class WorkflowStreamAuditContext {

    private final AtomicReference<StringBuilder> fullText = new AtomicReference<>(new StringBuilder());
    private final AtomicReference<String> runId = new AtomicReference<>(null);
    private final AtomicReference<String> conversationId = new AtomicReference<>(null);
    private final AtomicReference<String> status = new AtomicReference<>("FAILED");
    private final AtomicReference<Map<String, Object>> outputs = new AtomicReference<>(null);
    private final long startTimeMs = System.currentTimeMillis();
    private final ConcurrentLinkedQueue<Map<String, Object>> steps = new ConcurrentLinkedQueue<>();
    private final AtomicReference<Map<String, Object>> summary = new AtomicReference<>(null);

    /**
     * 是否在每次 node_started 时清空已积累的 text（自由实验常用，标准演练不重置）。
     */
    private final boolean resetFullTextOnNodeStarted;

    public WorkflowStreamAuditContext() {
        this(false);
    }

    public WorkflowStreamAuditContext(boolean resetFullTextOnNodeStarted) {
        this.resetFullTextOnNodeStarted = resetFullTextOnNodeStarted;
    }

    public AtomicReference<StringBuilder> getFullText() {
        return fullText;
    }

    public AtomicReference<String> getRunId() {
        return runId;
    }

    public AtomicReference<String> getConversationId() {
        return conversationId;
    }

    public AtomicReference<String> getStatus() {
        return status;
    }

    public AtomicReference<Map<String, Object>> getOutputs() {
        return outputs;
    }

    public long getStartTimeMs() {
        return startTimeMs;
    }

    public ConcurrentLinkedQueue<Map<String, Object>> getSteps() {
        return steps;
    }

    public AtomicReference<Map<String, Object>> getSummary() {
        return summary;
    }

    public boolean isResetFullTextOnNodeStarted() {
        return resetFullTextOnNodeStarted;
    }
}
