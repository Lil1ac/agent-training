package com.dify.infra.app.knowledge.segment.manager;

import com.dify.infra.app.core.DifyAppApiSupport;
import com.dify.infra.app.core.DifyAppWebClientProvider;
import com.dify.infra.app.knowledge.segment.dto.*;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Mono;

/**
 * Dify 知识库文档块（段落/子块）API（service-api）。
 * <p>
 * 对应 API 分类：文档块。路径前缀 /datasets/{dataset_id}/documents/{document_id}/segments。
 * </p>
 */
@Component
public class DifyAppSegmentManager extends DifyAppApiSupport {

    public DifyAppSegmentManager(DifyAppWebClientProvider webClientProvider) {
        super(webClientProvider.getWebClient());
    }

    /** 从文档获取块列表。对应 API：GET /v1/datasets/{dataset_id}/documents/{document_id}/segments。 */
    public Mono<SegmentListResponse> listSegments(String apiKey, String datasetId, String documentId, SegmentListQuery query) {
        String path = "/datasets/{dataset_id}/documents/{document_id}/segments";
        return webClient.get()
                .uri(uriBuilder -> {
                    uriBuilder.path(path);
                    if (query != null) {
                        if (StringUtils.hasText(query.getKeyword())) {
                            uriBuilder.queryParam("keyword", query.getKeyword());
                        }
                        if (StringUtils.hasText(query.getStatus())) {
                            uriBuilder.queryParam("status", query.getStatus());
                        }
                        if (query.getPage() != null) {
                            uriBuilder.queryParam("page", query.getPage());
                        }
                        if (query.getLimit() != null) {
                            uriBuilder.queryParam("limit", query.getLimit());
                        }
                    }
                    return uriBuilder.build(datasetId, documentId);
                })
                .accept(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + apiKey)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(SegmentListResponse.class);
    }

    /** 向文档添加块。对应 API：POST /v1/datasets/{dataset_id}/documents/{document_id}/segments。 */
    public Mono<SegmentListResponse> createSegments(String apiKey, String datasetId, String documentId, CreateSegmentsRequest request) {
        String path = "/datasets/{dataset_id}/documents/{document_id}/segments";
        return webClient.post()
                .uri(path, datasetId, documentId)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + apiKey)
                .bodyValue(request)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(SegmentListResponse.class);
    }

    /** 获取块详情。对应 API：GET /v1/datasets/{dataset_id}/documents/{document_id}/segments/{segment_id}。 */
    public Mono<Segment> getSegment(String apiKey, String datasetId, String documentId, String segmentId) {
        String path = "/datasets/{dataset_id}/documents/{document_id}/segments/{segment_id}";
        return webClient.get()
                .uri(path, datasetId, documentId, segmentId)
                .accept(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + apiKey)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(Segment.class);
    }

    /** 获取子块列表。对应 API：GET .../segments/{segment_id}/child_chunks。 */
    public Mono<ChildChunkListResponse> listChildChunks(String apiKey, String datasetId, String documentId, String segmentId, ChildChunkListQuery query) {
        String path = "/datasets/{dataset_id}/documents/{document_id}/segments/{segment_id}/child_chunks";
        return webClient.get()
                .uri(uriBuilder -> {
                    uriBuilder.path(path);
                    if (query != null) {
                        if (StringUtils.hasText(query.getKeyword())) {
                            uriBuilder.queryParam("keyword", query.getKeyword());
                        }
                        if (query.getPage() != null) {
                            uriBuilder.queryParam("page", query.getPage());
                        }
                        if (query.getLimit() != null) {
                            uriBuilder.queryParam("limit", query.getLimit());
                        }
                    }
                    return uriBuilder.build(datasetId, documentId, segmentId);
                })
                .accept(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + apiKey)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(ChildChunkListResponse.class);
    }

    /** 创建子块。对应 API：POST .../segments/{segment_id}/child_chunks。 */
    public Mono<ChildChunkResponse> createChildChunk(String apiKey, String datasetId, String documentId, String segmentId, CreateChildChunkRequest request) {
        String path = "/datasets/{dataset_id}/documents/{document_id}/segments/{segment_id}/child_chunks";
        return webClient.post()
                .uri(path, datasetId, documentId, segmentId)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + apiKey)
                .bodyValue(request)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(ChildChunkResponse.class);
    }

    /** 获取子块详情。对应 API：GET .../child_chunks/{child_chunk_id}。 */
    public Mono<ChildChunkResponse> getChildChunk(String apiKey, String datasetId, String documentId, String segmentId, String childChunkId) {
        String path = "/datasets/{dataset_id}/documents/{document_id}/segments/{segment_id}/child_chunks/{child_chunk_id}";
        return webClient.get()
                .uri(path, datasetId, documentId, segmentId, childChunkId)
                .accept(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + apiKey)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(ChildChunkResponse.class);
    }

    /** 更新子块。对应 API：PATCH .../child_chunks/{child_chunk_id}。 */
    public Mono<ChildChunkResponse> updateChildChunk(String apiKey, String datasetId, String documentId, String segmentId, String childChunkId, UpdateChildChunkRequest request) {
        String path = "/datasets/{dataset_id}/documents/{document_id}/segments/{segment_id}/child_chunks/{child_chunk_id}";
        return webClient.patch()
                .uri(path, datasetId, documentId, segmentId, childChunkId)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + apiKey)
                .bodyValue(request)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(ChildChunkResponse.class);
    }

    /** 删除子块。对应 API：DELETE .../child_chunks/{child_chunk_id}。 */
    public Mono<Void> deleteChildChunk(String apiKey, String datasetId, String documentId, String segmentId, String childChunkId) {
        String path = "/datasets/{dataset_id}/documents/{document_id}/segments/{segment_id}/child_chunks/{child_chunk_id}";
        return webClient.delete()
                .uri(path, datasetId, documentId, segmentId, childChunkId)
                .header("Authorization", "Bearer " + apiKey)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(Void.class);
    }
}
