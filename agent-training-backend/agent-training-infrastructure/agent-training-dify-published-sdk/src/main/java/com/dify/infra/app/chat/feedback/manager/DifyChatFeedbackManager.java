package com.dify.infra.app.chat.feedback.manager;

import com.dify.infra.app.chat.feedback.dto.AppFeedbacksResponse;
import com.dify.infra.app.chat.feedback.dto.MessageFeedbackRequest;
import com.dify.infra.app.chat.message.dto.SuccessResultResponse;
import com.dify.infra.app.core.DifyAppApiSupport;
import com.dify.infra.app.core.DifyAppWebClientProvider;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

/**
 * Dify 聊天工作流消息反馈 API（service-api）。
 */
@Component
public class DifyChatFeedbackManager extends DifyAppApiSupport {

    public DifyChatFeedbackManager(DifyAppWebClientProvider webClientProvider) {
        super(webClientProvider.getWebClient());
    }

    /**
     * 提交消息反馈（点赞/点踩）。对应 API：POST /messages/{message_id}/feedbacks。
     */
    public Mono<SuccessResultResponse> postMessageFeedback(String appApiKey, String messageId, MessageFeedbackRequest request) {
        String path = "/messages/" + messageId + "/feedbacks";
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
     * 获取应用反馈列表。对应 API：GET /app/feedbacks。
     */
    public Mono<AppFeedbacksResponse> getAppFeedbacks(String appApiKey, Integer page, Integer limit) {
        String path = "/app/feedbacks";
        return webClient.get()
                .uri(uriBuilder -> {
                    uriBuilder.path(path);
                    if (page != null) uriBuilder.queryParam("page", page);
                    if (limit != null) uriBuilder.queryParam("limit", limit);
                    return uriBuilder.build();
                })
                .accept(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + appApiKey)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(AppFeedbacksResponse.class);
    }
}
