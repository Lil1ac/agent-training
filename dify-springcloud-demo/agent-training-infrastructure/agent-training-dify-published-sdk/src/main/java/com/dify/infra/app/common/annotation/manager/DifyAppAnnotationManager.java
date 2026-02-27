package com.dify.infra.app.common.annotation.manager;

import com.dify.infra.app.common.annotation.dto.*;
import com.dify.infra.app.core.DifyAppApiSupport;
import com.dify.infra.app.core.DifyAppWebClientProvider;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Mono;

/**
 * Dify 发布态应用标注管理 API（service-api），Chat 与 Completion 应用共用，路径 /apps/annotations。
 */
@Component
public class DifyAppAnnotationManager extends DifyAppApiSupport {

    public DifyAppAnnotationManager(DifyAppWebClientProvider webClientProvider) {
        super(webClientProvider.getWebClient());
    }

    public Mono<AnnotationListResponse> listAnnotations(String appApiKey, Integer page, Integer limit) {
        String path = "/apps/annotations";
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
                .bodyToMono(AnnotationListResponse.class);
    }

    public Mono<AnnotationItem> createAnnotation(String appApiKey, CreateAnnotationRequest request) {
        String path = "/apps/annotations";
        return webClient.post()
                .uri(path)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + appApiKey)
                .bodyValue(request)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(AnnotationItem.class);
    }

    public Mono<AnnotationItem> updateAnnotation(String appApiKey, String annotationId, UpdateAnnotationRequest request) {
        String path = "/apps/annotations/" + annotationId;
        return webClient.put()
                .uri(path)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + appApiKey)
                .bodyValue(request)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(AnnotationItem.class);
    }

    public Mono<Void> deleteAnnotation(String appApiKey, String annotationId) {
        String path = "/apps/annotations/" + annotationId;
        return webClient.delete()
                .uri(path)
                .header("Authorization", "Bearer " + appApiKey)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(Void.class);
    }

    public Mono<AsyncJobResponse> annotationReplySettings(String appApiKey, String action, InitialAnnotationReplySettingsRequest request) {
        if (!StringUtils.hasText(action) || (!"enable".equals(action) && !"disable".equals(action))) {
            return Mono.error(new IllegalArgumentException("action 必须为 enable 或 disable"));
        }
        String path = "/apps/annotation-reply/" + action;
        return webClient.post()
                .uri(path)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + appApiKey)
                .bodyValue(request)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(AsyncJobResponse.class);
    }
}
