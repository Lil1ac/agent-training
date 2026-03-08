package com.dify.infra.app.knowledge.dataset.manager;

import com.dify.infra.app.core.DifyAppApiSupport;
import com.dify.infra.app.core.DifyAppWebClientProvider;
import com.dify.infra.app.knowledge.dataset.dto.*;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Mono;

/**
 * Dify 知识库（数据集）API（service-api）。
 * <p>
 * 对应 API 分类：数据集。路径前缀 /datasets。
 * </p>
 */
@Component
public class DifyAppDatasetManager extends DifyAppApiSupport {

    public DifyAppDatasetManager(DifyAppWebClientProvider webClientProvider) {
        super(webClientProvider.getWebClient());
    }

    /**
     * 获取知识库列表。对应 API：GET /v1/datasets。
     */
    public Mono<DatasetListResponse> listDatasets(String apiKey, DatasetListQuery query) {
        String path = "/datasets";
        return webClient.get()
                .uri(uriBuilder -> {
                    uriBuilder.path(path);
                    if (query != null) {
                        if (StringUtils.hasText(query.getKeyword())) {
                            uriBuilder.queryParam("keyword", query.getKeyword());
                        }
                        if (!CollectionUtils.isEmpty(query.getTagIds())) {
                            uriBuilder.queryParam("tag_ids", query.getTagIds());
                        }
                        if (query.getPage() != null) {
                            uriBuilder.queryParam("page", query.getPage());
                        }
                        if (query.getLimit() != null) {
                            uriBuilder.queryParam("limit", query.getLimit());
                        }
                        if (query.getIncludeAll() != null) {
                            uriBuilder.queryParam("include_all", query.getIncludeAll());
                        }
                    }
                    return uriBuilder.build();
                })
                .accept(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + apiKey)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(DatasetListResponse.class);
    }

    /**
     * 创建空知识库。对应 API：POST /v1/datasets。
     */
    public Mono<Dataset> createDataset(String apiKey, CreateDatasetRequest request) {
        String path = "/datasets";
        return webClient.post()
                .uri(path)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + apiKey)
                .bodyValue(request)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(Dataset.class);
    }

    /**
     * 获取知识库详情。对应 API：GET /v1/datasets/{dataset_id}。
     */
    public Mono<Dataset> getDataset(String apiKey, String datasetId) {
        String path = "/datasets/{dataset_id}";
        return webClient.get()
                .uri(path, datasetId)
                .accept(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + apiKey)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(Dataset.class);
    }

    /**
     * 更新知识库。对应 API：PATCH /v1/datasets/{dataset_id}。
     */
    public Mono<Dataset> updateDataset(String apiKey, String datasetId, UpdateDatasetRequest request) {
        String path = "/datasets/{dataset_id}";
        return webClient.patch()
                .uri(path, datasetId)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + apiKey)
                .bodyValue(request)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(Dataset.class);
    }

    /**
     * 删除知识库。对应 API：DELETE /v1/datasets/{dataset_id}。
     */
    public Mono<Void> deleteDataset(String apiKey, String datasetId) {
        String path = "/datasets/{dataset_id}";
        return webClient.delete()
                .uri(path, datasetId)
                .header("Authorization", "Bearer " + apiKey)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(Void.class);
    }

    /**
     * 从知识库检索块。对应 API：POST /v1/datasets/{dataset_id}/retrieve。
     */
    public Mono<RetrieveResponse> retrieve(String apiKey, String datasetId, RetrieveRequest request) {
        String path = "/datasets/{dataset_id}/retrieve";
        return webClient.post()
                .uri(path, datasetId)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + apiKey)
                .bodyValue(request)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(RetrieveResponse.class);
    }
}
