package com.dify.infra.app.chat.feedback.client;

import com.dify.infra.app.chat.feedback.dto.AppFeedbacksResponse;
import com.dify.infra.app.chat.feedback.dto.MessageFeedbackRequest;
import com.dify.infra.app.chat.feedback.manager.DifyChatFeedbackManager;
import com.dify.infra.app.chat.message.dto.SuccessResultResponse;
import org.springframework.stereotype.Component;

/**
 * Dify 聊天工作流消息反馈 Client（service-api）。仅暴露阻塞方法。
 */
@Component
public class DifyChatFeedbackClient {

    private final DifyChatFeedbackManager feedbackManager;

    public DifyChatFeedbackClient(DifyChatFeedbackManager feedbackManager) {
        this.feedbackManager = feedbackManager;
    }

    public SuccessResultResponse postMessageFeedbackBlocking(String appApiKey, String messageId, MessageFeedbackRequest request) {
        return feedbackManager.postMessageFeedback(appApiKey, messageId, request).block();
    }

    public AppFeedbacksResponse getAppFeedbacksBlocking(String appApiKey, Integer page, Integer limit) {
        return feedbackManager.getAppFeedbacks(appApiKey, page, limit).block();
    }
}
