package com.dify.infra.app.knowledge.model.manager;

import com.dify.infra.app.core.DifyAppApiSupport;
import com.dify.infra.app.core.DifyAppWebClientProvider;
import com.dify.infra.app.knowledge.model.dto.EmbeddingModelsResponse;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

/**
 * Dify 知识库模型 API（service-api）。
 * <p>
 * 对应 API 分类：模型。
 * </p>
 */
@Component
public class DifyAppKnowledgeModelManager extends DifyAppApiSupport {

    public DifyAppKnowledgeModelManager(DifyAppWebClientProvider webClientProvider) {
        super(webClientProvider.getWebClient());
    }

    /**
     * 获取可用的嵌入模型列表。对应 API：GET /v1/workspaces/current/models/model-types/text-embedding。
     */
    public Mono<EmbeddingModelsResponse> getEmbeddingModels(String apiKey) {
        String path = "/workspaces/current/models/model-types/text-embedding";
        return webClient.get()
                .uri(path)
                .accept(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + apiKey)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(EmbeddingModelsResponse.class);
    }
}
