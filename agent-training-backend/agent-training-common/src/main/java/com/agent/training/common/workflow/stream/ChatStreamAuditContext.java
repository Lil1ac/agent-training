package com.agent.training.common.workflow.stream;

/**
 * 聊天工作流（advanced-chat）流式运行时的审计上下文。
 * 继承 {@link WorkflowStreamAuditContext}，复用 runId、outputs、steps、fullText、conversationId 等；
 * 由 {@link ChatWorkflowStreamEventParser} 填充（含 message / message_end 等 chat 专有事件）。
 * 落库时仍通过 WorkflowStreamTraceBuilder 从本上下文（基类字段）构建 trace。
 */
public class ChatStreamAuditContext extends WorkflowStreamAuditContext {

    public ChatStreamAuditContext() {
        super(true);
    }
}
