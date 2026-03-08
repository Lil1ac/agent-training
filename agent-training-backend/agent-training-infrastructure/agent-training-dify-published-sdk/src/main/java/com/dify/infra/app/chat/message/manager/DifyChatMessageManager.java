package com.dify.infra.app.chat.message.manager;

import com.dify.infra.app.chat.message.dto.*;
import com.dify.infra.app.core.DifyAppApiSupport;
import com.dify.infra.app.core.DifyAppWebClientProvider;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Dify 聊天工作流对话消息 API（service-api）。
 */
@Component
public class DifyChatMessageManager extends DifyAppApiSupport {

    public DifyChatMessageManager(DifyAppWebClientProvider webClientProvider) {
        super(webClientProvider.getWebClient());
    }

    /**
     * 发送对话消息（阻塞模式）。对应 API：POST /chat-messages，response_mode=blocking。
     */
    public Mono<ChatCompletionResponse> sendChatMessage(String appApiKey, ChatRequest request) {
        if (request.getResponseMode() == null) {
            request.setResponseMode("blocking");
        }
        String path = "/chat-messages";
        return webClient.post()
                .uri(path)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + appApiKey)
                .bodyValue(request)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(ChatCompletionResponse.class);
    }

    /**
     * 发送对话消息（流式 SSE）。对应 API：POST /chat-messages，response_mode=streaming。
     */
    public Flux<ServerSentEvent<ChatStreamEvent>> sendChatMessageStream(String appApiKey, ChatRequest request) {
        if (request.getResponseMode() == null) {
            request.setResponseMode("streaming");
        }
        String path = "/chat-messages";
        return webClient.post()
                .uri(path)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.TEXT_EVENT_STREAM)
                .header("Authorization", "Bearer " + appApiKey)
                .bodyValue(request)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToFlux(new ParameterizedTypeReference<ServerSentEvent<ChatStreamEvent>>() {});
    }

    /**
     * 停止生成对话消息。对应 API：POST /chat-messages/{task_id}/stop。
     */
    public Mono<SuccessResultResponse> stopChatMessage(String appApiKey, String taskId, StopChatRequest request) {
        String path = "/chat-messages/" + taskId + "/stop";
        return webClient.post()
                .uri(path)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + appApiKey)
                .bodyValue(request)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(SuccessResultResponse.class);
    }

    /**
     * 获取下一轮建议问题列表。对应 API：GET /messages/{message_id}/suggested。
     */
    public Mono<SuggestedQuestionsResponse> getSuggestedQuestions(String appApiKey, String messageId, String user) {
        String path = "/messages/" + messageId + "/suggested";
        return webClient.get()
                .uri(uriBuilder -> uriBuilder.path(path).queryParam("user", user).build())
                .accept(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + appApiKey)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(SuggestedQuestionsResponse.class);
    }
}
