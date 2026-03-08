package com.dify.infra.app.chat.conversation.client;

import com.dify.infra.app.chat.conversation.dto.*;
import com.dify.infra.app.chat.conversation.manager.DifyChatConversationManager;
import org.springframework.stereotype.Component;

/**
 * Dify 聊天工作流会话管理 Client（service-api）。仅暴露阻塞方法。
 */
@Component
public class DifyChatConversationClient {

    private final DifyChatConversationManager conversationManager;

    public DifyChatConversationClient(DifyChatConversationManager conversationManager) {
        this.conversationManager = conversationManager;
    }

    public ConversationHistoryResponse getConversationHistoryBlocking(String appApiKey, String conversationId, String user, String firstId, Integer limit) {
        return conversationManager.getConversationHistory(appApiKey, conversationId, user, firstId, limit).block();
    }

    public ConversationsListResponse getConversationsBlocking(String appApiKey, String user, String lastId, Integer limit, String sortBy) {
        return conversationManager.getConversations(appApiKey, user, lastId, limit, sortBy).block();
    }

    public void deleteConversationBlocking(String appApiKey, String conversationId, DeleteConversationRequest request) {
        conversationManager.deleteConversation(appApiKey, conversationId, request).block();
    }

    public ConversationListItem renameConversationBlocking(String appApiKey, String conversationId, ConversationRenameRequest request) {
        return conversationManager.renameConversation(appApiKey, conversationId, request).block();
    }

    public ConversationVariablesResponse getConversationVariablesBlocking(String appApiKey, String conversationId, String user, String lastId, Integer limit) {
        return conversationManager.getConversationVariables(appApiKey, conversationId, user, lastId, limit).block();
    }
}
