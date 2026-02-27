package com.dify.infra.app.chat.conversation.manager;

import com.dify.infra.app.chat.conversation.dto.*;
import com.dify.infra.app.core.DifyAppApiSupport;
import com.dify.infra.app.core.DifyAppWebClientProvider;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Mono;

/**
 * Dify 聊天工作流会话管理 API（service-api）。
 */
@Component
public class DifyChatConversationManager extends DifyAppApiSupport {

    public DifyChatConversationManager(DifyAppWebClientProvider webClientProvider) {
        super(webClientProvider.getWebClient());
    }

    /**
     * 获取会话历史消息。对应 API：GET /messages。
     */
    public Mono<ConversationHistoryResponse> getConversationHistory(String appApiKey, String conversationId, String user, String firstId, Integer limit) {
        String path = "/messages";
        return webClient.get()
                .uri(uriBuilder -> {
                    uriBuilder.path(path).queryParam("conversation_id", conversationId).queryParam("user", user);
                    if (StringUtils.hasText(firstId)) uriBuilder.queryParam("first_id", firstId);
                    if (limit != null) uriBuilder.queryParam("limit", limit);
                    return uriBuilder.build();
                })
                .accept(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + appApiKey)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(ConversationHistoryResponse.class);
    }

    /**
     * 获取会话列表。对应 API：GET /conversations。
     */
    public Mono<ConversationsListResponse> getConversations(String appApiKey, String user, String lastId, Integer limit, String sortBy) {
        String path = "/conversations";
        return webClient.get()
                .uri(uriBuilder -> {
                    uriBuilder.path(path).queryParam("user", user);
                    if (StringUtils.hasText(lastId)) uriBuilder.queryParam("last_id", lastId);
                    if (limit != null) uriBuilder.queryParam("limit", limit);
                    if (StringUtils.hasText(sortBy)) uriBuilder.queryParam("sort_by", sortBy);
                    return uriBuilder.build();
                })
                .accept(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + appApiKey)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(ConversationsListResponse.class);
    }

    /**
     * 删除会话。对应 API：DELETE /conversations/{conversation_id}。
     */
    public Mono<Void> deleteConversation(String appApiKey, String conversationId, DeleteConversationRequest request) {
        String path = "/conversations/" + conversationId;
        return webClient.method(HttpMethod.DELETE)
                .uri(path)
                .contentType(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + appApiKey)
                .body(BodyInserters.fromValue(request))
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(Void.class);
    }

    /**
     * 会话重命名。对应 API：POST /conversations/{conversation_id}/name。
     */
    public Mono<ConversationListItem> renameConversation(String appApiKey, String conversationId, ConversationRenameRequest request) {
        String path = "/conversations/" + conversationId + "/name";
        return webClient.post()
                .uri(path)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + appApiKey)
                .bodyValue(request)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(ConversationListItem.class);
    }

    /**
     * 获取对话变量。对应 API：GET /conversations/{conversation_id}/variables。
     */
    public Mono<ConversationVariablesResponse> getConversationVariables(String appApiKey, String conversationId, String user, String lastId, Integer limit) {
        String path = "/conversations/" + conversationId + "/variables";
        return webClient.get()
                .uri(uriBuilder -> {
                    uriBuilder.path(path).queryParam("user", user);
                    if (StringUtils.hasText(lastId)) uriBuilder.queryParam("last_id", lastId);
                    if (limit != null) uriBuilder.queryParam("limit", limit);
                    return uriBuilder.build();
                })
                .accept(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + appApiKey)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(ConversationVariablesResponse.class);
    }
}
