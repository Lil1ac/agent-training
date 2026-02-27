package com.dify.infra.app.chat;

import com.dify.infra.app.chat.conversation.client.DifyChatConversationClient;
import com.dify.infra.app.chat.feedback.client.DifyChatFeedbackClient;
import com.dify.infra.app.chat.message.client.DifyChatMessageClient;
import com.dify.infra.app.chat.speech.client.DifyChatSpeechClient;
import com.dify.infra.app.common.annotation.client.DifyAppAnnotationClient;
import com.dify.infra.app.common.appinfo.client.DifyAppInfoClient;
import com.dify.infra.app.common.files.client.DifyAppFilesClient;
import lombok.Getter;
import org.springframework.stereotype.Component;

/**
 * Dify 聊天工作流（Chatflow）统一门面。
 * <p>
 * 聚合对话消息、消息反馈、会话管理、语音与文字转换、标注管理，以及公用能力（文件、应用配置），
 * 便于业务方单一注入后使用聊天工作流全部 API。
 * </p>
 *
 * @see DifyChatMessageClient
 * @see DifyChatFeedbackClient
 * @see DifyChatConversationClient
 * @see DifyChatSpeechClient
 * @see DifyAppAnnotationClient
 * @see DifyAppFilesClient
 * @see DifyAppInfoClient
 */
@Component
@Getter
public class DifyChatflowClient {

    private final DifyChatMessageClient messageClient;
    private final DifyChatFeedbackClient feedbackClient;
    private final DifyChatConversationClient conversationClient;
    private final DifyChatSpeechClient speechClient;
    private final DifyAppAnnotationClient annotationClient;
    private final DifyAppFilesClient filesClient;
    private final DifyAppInfoClient appInfoClient;

    public DifyChatflowClient(DifyChatMessageClient messageClient,
                              DifyChatFeedbackClient feedbackClient,
                              DifyChatConversationClient conversationClient,
                              DifyChatSpeechClient speechClient,
                              DifyAppAnnotationClient annotationClient,
                              DifyAppFilesClient filesClient,
                              DifyAppInfoClient appInfoClient) {
        this.messageClient = messageClient;
        this.feedbackClient = feedbackClient;
        this.conversationClient = conversationClient;
        this.speechClient = speechClient;
        this.annotationClient = annotationClient;
        this.filesClient = filesClient;
        this.appInfoClient = appInfoClient;
    }
}
