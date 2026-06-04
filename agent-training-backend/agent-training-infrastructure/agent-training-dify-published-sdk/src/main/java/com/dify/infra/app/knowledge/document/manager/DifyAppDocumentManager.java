package com.dify.infra.app.knowledge.document.manager;

import com.dify.infra.app.core.DifyAppApiSupport;
import com.dify.infra.app.core.DifyAppWebClientProvider;
import com.dify.infra.app.knowledge.document.dto.*;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.reactive.function.BodyInserters;
import reactor.core.publisher.Mono;

/**
 * Dify 知识库文档 API（service-api）。
 * <p>
 * 对应 API 分类：文档。路径前缀 /datasets/{dataset_id}/...。
 * </p>
 */
@Component
public class DifyAppDocumentManager extends DifyAppApiSupport {

    private final ObjectMapper objectMapper;

    public DifyAppDocumentManager(DifyAppWebClientProvider webClientProvider, ObjectMapper objectMapper) {
        super(webClientProvider.getWebClient());
        this.objectMapper = objectMapper != null ? objectMapper : new com.fasterxml.jackson.databind.ObjectMapper();
    }

    /**
     * 从文本创建文档。对应 API：POST /v1/datasets/{dataset_id}/document/create-by-text。
     */
    public Mono<DocumentCreationResponse> createDocumentByText(String apiKey, String datasetId, CreateDocumentByTextRequest request) {
        String path = "/datasets/{dataset_id}/document/create-by-text";
        return webClient.post()
                .uri(path, datasetId)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + apiKey)
                .bodyValue(request)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(DocumentCreationResponse.class);
    }

    /**
     * 从文件创建文档。对应 API：POST /v1/datasets/{dataset_id}/document/create-by-file，multipart：data + file。
     */
    public Mono<DocumentCreationResponse> createDocumentByFile(String apiKey, String datasetId, Resource fileResource, CreateDocumentByFileRequest dataRequest) {
        String path = "/datasets/{dataset_id}/document/create-by-file";
        String dataJson;
        try {
            dataJson = objectMapper.writeValueAsString(dataRequest);
        } catch (JsonProcessingException e) {
            return Mono.error(new IllegalArgumentException("createDocumentByFile data 序列化失败", e));
        }
        MultipartBodyBuilder bodyBuilder = new MultipartBodyBuilder();
        // Dify 知识库 API 要求 data 是 multipart/form-data 中的 JSON 字符串字段，而不是 application/json 子 part。
        bodyBuilder.part("data", dataJson);
        bodyBuilder.part("file", fileResource);

        return webClient.post()
                .uri(path, datasetId)
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .accept(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + apiKey)
                .body(BodyInserters.fromMultipartData(bodyBuilder.build()))
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(DocumentCreationResponse.class);
    }

    /**
     * 获取文档列表。对应 API：GET /v1/datasets/{dataset_id}/documents。
     */
    public Mono<DocumentListResponse> listDocuments(String apiKey, String datasetId, DocumentListQuery query) {
        String path = "/datasets/{dataset_id}/documents";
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
                    return uriBuilder.build(datasetId);
                })
                .accept(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + apiKey)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(DocumentListResponse.class);
    }

    /**
     * 获取文档详情。对应 API：GET /v1/datasets/{dataset_id}/documents/{document_id}。
     */
    public Mono<Document> getDocument(String apiKey, String datasetId, String documentId) {
        String path = "/datasets/{dataset_id}/documents/{document_id}";
        return webClient.get()
                .uri(path, datasetId, documentId)
                .accept(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + apiKey)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(Document.class);
    }

    /**
     * 删除文档。对应 API：DELETE /v1/datasets/{dataset_id}/documents/{document_id}。
     */
    public Mono<Void> deleteDocument(String apiKey, String datasetId, String documentId) {
        String path = "/datasets/{dataset_id}/documents/{document_id}";
        return webClient.delete()
                .uri(path, datasetId, documentId)
                .header("Authorization", "Bearer " + apiKey)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(Void.class);
    }

    /**
     * 获取文档索引进度。对应 API：GET /v1/datasets/{dataset_id}/documents/{batch}/indexing-status。
     */
    public Mono<IndexingStatusResponse> getIndexingStatus(String apiKey, String datasetId, String batch) {
        String path = "/datasets/{dataset_id}/documents/{batch}/indexing-status";
        return webClient.get()
                .uri(path, datasetId, batch)
                .accept(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + apiKey)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(IndexingStatusResponse.class);
    }

    /**
     * 批量更新文档状态。对应 API：PATCH /v1/datasets/{dataset_id}/documents/status/{action}。
     */
    public Mono<Void> updateDocumentsStatus(String apiKey, String datasetId, String action, UpdateDocumentsStatusRequest request) {
        String path = "/datasets/{dataset_id}/documents/status/{action}";
        return webClient.patch()
                .uri(path, datasetId, action)
                .contentType(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + apiKey)
                .bodyValue(request)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .toBodilessEntity()
                .then();
    }
}
