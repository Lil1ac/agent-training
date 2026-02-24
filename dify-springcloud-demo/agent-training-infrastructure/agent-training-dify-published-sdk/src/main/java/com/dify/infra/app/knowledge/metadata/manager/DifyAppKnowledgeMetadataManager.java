package com.dify.infra.app.knowledge.metadata.manager;

import com.dify.infra.app.core.DifyAppApiSupport;
import com.dify.infra.app.core.DifyAppWebClientProvider;
import com.dify.infra.app.knowledge.metadata.dto.CreateTagRequest;
import com.dify.infra.app.knowledge.metadata.dto.DatasetTag;
import com.dify.infra.app.knowledge.metadata.dto.DeleteTagRequest;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.util.List;

/**
 * Dify 知识库元数据和标签 API（service-api）。
 * <p>
 * 对应 API 分类：元数据和标签。路径 /datasets/tags。
 * </p>
 */
@Component
public class DifyAppKnowledgeMetadataManager extends DifyAppApiSupport {

    private static final ParameterizedTypeReference<List<DatasetTag>> TAG_LIST_TYPE = new ParameterizedTypeReference<>() {};

    public DifyAppKnowledgeMetadataManager(DifyAppWebClientProvider webClientProvider) {
        super(webClientProvider.getWebClient());
    }

    /**
     * 获取知识库类型标签列表。对应 API：GET /v1/datasets/tags。响应为标签数组。
     */
    public Mono<List<DatasetTag>> listTags(String apiKey) {
        String path = "/datasets/tags";
        return webClient.get()
                .uri(path)
                .accept(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + apiKey)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(TAG_LIST_TYPE);
    }

    /**
     * 创建知识库类型标签。对应 API：POST /v1/datasets/tags。
     */
    public Mono<DatasetTag> createTag(String apiKey, CreateTagRequest request) {
        String path = "/datasets/tags";
        return webClient.post()
                .uri(path)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + apiKey)
                .bodyValue(request)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(DatasetTag.class);
    }

    /**
     * 删除知识库类型标签。对应 API：DELETE /v1/datasets/tags。
     */
    public Mono<Void> deleteTag(String apiKey, DeleteTagRequest request) {
        String path = "/datasets/tags";
        return webClient.method(HttpMethod.DELETE)
                .uri(path)
                .header("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                .header("Authorization", "Bearer " + apiKey)
                .bodyValue(request)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .toBodilessEntity()
                .then();
    }
}
