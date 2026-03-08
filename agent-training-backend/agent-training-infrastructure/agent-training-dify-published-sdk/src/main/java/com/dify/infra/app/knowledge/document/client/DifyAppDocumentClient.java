package com.dify.infra.app.knowledge.document.client;

import com.dify.infra.app.knowledge.document.dto.*;
import com.dify.infra.app.knowledge.document.manager.DifyAppDocumentManager;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

/**
 * Dify 知识库文档 Client（service-api）。
 * <p>
 * 鉴权方式：{@code Authorization: Bearer {API_KEY}}。仅提供阻塞方法；需响应式时请直接注入 {@link DifyAppDocumentManager}。
 * </p>
 *
 * @see DifyAppDocumentManager
 */
@Component
public class DifyAppDocumentClient {

    private final DifyAppDocumentManager documentManager;

    public DifyAppDocumentClient(DifyAppDocumentManager documentManager) {
        this.documentManager = documentManager;
    }

    /** 从文本创建文档。对应 API：POST /v1/datasets/{dataset_id}/document/create-by-text。 */
    public DocumentCreationResponse createDocumentByTextBlocking(String apiKey, String datasetId, CreateDocumentByTextRequest request) {
        return documentManager.createDocumentByText(apiKey, datasetId, request).block();
    }

    /** 从文件创建文档。对应 API：POST /v1/datasets/{dataset_id}/document/create-by-file。 */
    public DocumentCreationResponse createDocumentByFileBlocking(String apiKey, String datasetId, Resource fileResource, CreateDocumentByFileRequest dataRequest) {
        return documentManager.createDocumentByFile(apiKey, datasetId, fileResource, dataRequest).block();
    }

    /** 获取文档列表。对应 API：GET /v1/datasets/{dataset_id}/documents。 */
    public DocumentListResponse listDocumentsBlocking(String apiKey, String datasetId, DocumentListQuery query) {
        return documentManager.listDocuments(apiKey, datasetId, query).block();
    }

    /** 获取文档详情。对应 API：GET /v1/datasets/{dataset_id}/documents/{document_id}。 */
    public Document getDocumentBlocking(String apiKey, String datasetId, String documentId) {
        return documentManager.getDocument(apiKey, datasetId, documentId).block();
    }

    /** 删除文档。对应 API：DELETE /v1/datasets/{dataset_id}/documents/{document_id}。 */
    public void deleteDocumentBlocking(String apiKey, String datasetId, String documentId) {
        documentManager.deleteDocument(apiKey, datasetId, documentId).block();
    }

    /** 获取文档索引进度。对应 API：GET /v1/datasets/{dataset_id}/documents/{batch}/indexing-status。 */
    public IndexingStatusResponse getIndexingStatusBlocking(String apiKey, String datasetId, String batch) {
        return documentManager.getIndexingStatus(apiKey, datasetId, batch).block();
    }

    /** 批量更新文档状态。对应 API：PATCH /v1/datasets/{dataset_id}/documents/status/{action}。 */
    public void updateDocumentsStatusBlocking(String apiKey, String datasetId, String action, UpdateDocumentsStatusRequest request) {
        documentManager.updateDocumentsStatus(apiKey, datasetId, action, request).block();
    }
}
