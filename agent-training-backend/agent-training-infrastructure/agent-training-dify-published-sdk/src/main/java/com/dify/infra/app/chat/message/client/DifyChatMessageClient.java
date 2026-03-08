package com.dify.infra.app.chat.message.client;

import com.dify.infra.app.chat.message.dto.*;
import com.dify.infra.app.chat.message.manager.DifyChatMessageManager;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

/**
 * Dify 聊天工作流对话消息 Client（service-api）。
 * <p>
 * 仅暴露阻塞方法；唯一保留的流式接口为发送对话消息 SSE（{@link #sendChatMessageStream}），用于聊天界面打字机效果。
 * </p>
 */
@Component
public class DifyChatMessageClient {

    private final DifyChatMessageManager messageManager;

    public DifyChatMessageClient(DifyChatMessageManager messageManager) {
        this.messageManager = messageManager;
    }

    /**
     * 发送对话消息（阻塞）。
     */
    public ChatCompletionResponse sendChatMessageBlocking(String appApiKey, ChatRequest request) {
        return messageManager.sendChatMessage(appApiKey, request).block();
    }

    /**
     * 发送对话消息（流式 SSE）。用于聊天界面边生成边展示。
     */
    public Flux<ServerSentEvent<ChatStreamEvent>> sendChatMessageStream(String appApiKey, ChatRequest request) {
        return messageManager.sendChatMessageStream(appApiKey, request);
    }

    /**
     * 停止生成对话消息（阻塞）。
     */
    public SuccessResultResponse stopChatMessageBlocking(String appApiKey, String taskId, StopChatRequest request) {
        return messageManager.stopChatMessage(appApiKey, taskId, request).block();
    }

    /**
     * 获取下一轮建议问题列表（阻塞）。
     */
    public SuggestedQuestionsResponse getSuggestedQuestionsBlocking(String appApiKey, String messageId, String user) {
        return messageManager.getSuggestedQuestions(appApiKey, messageId, user).block();
    }
}
