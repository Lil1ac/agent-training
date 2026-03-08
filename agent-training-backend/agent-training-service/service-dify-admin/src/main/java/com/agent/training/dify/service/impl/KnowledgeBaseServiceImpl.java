package com.agent.training.dify.service.impl;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.dify.service.KnowledgeBaseService;
import com.dify.infra.app.knowledge.dataset.client.DifyAppDatasetClient;
import com.dify.infra.app.knowledge.dataset.dto.Dataset;
import com.dify.infra.app.knowledge.dataset.dto.DatasetListQuery;
import com.dify.infra.app.knowledge.dataset.dto.DatasetListResponse;
import com.dify.infra.app.knowledge.document.client.DifyAppDocumentClient;
import com.dify.infra.app.knowledge.document.dto.DocumentListQuery;
import com.dify.infra.app.knowledge.document.dto.DocumentListResponse;
import com.dify.infra.app.knowledge.segment.client.DifyAppSegmentClient;
import com.dify.infra.app.knowledge.segment.dto.SegmentListQuery;
import com.dify.infra.app.knowledge.segment.dto.SegmentListResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;

@Service
@Slf4j
@RequiredArgsConstructor
public class KnowledgeBaseServiceImpl implements KnowledgeBaseService {

    private final DifyAppDatasetClient datasetClient;
    private final DifyAppDocumentClient documentClient;
    private final DifyAppSegmentClient segmentClient;

    @Value("${dify.api.knowledge-api-key:}")
    private String knowledgeApiKey;

    @Override
    public List<Dataset> listDatasets(DatasetListQuery query) {
        String apiKey = getKnowledgeApiKey();
        try {
            DatasetListResponse resp = datasetClient.listDatasetsBlocking(apiKey, query);
            return resp != null && resp.getData() != null ? resp.getData() : Collections.emptyList();
        } catch (Exception e) {
            log.error("获取知识库列表失败", e);
            throw new BusinessException("api_call_failed", "获取知识库列表失败: " + e.getMessage());
        }
    }

    @Override
    public Dataset getDataset(String datasetId) {
        String apiKey = getKnowledgeApiKey();
        try {
            return datasetClient.getDatasetBlocking(apiKey, datasetId);
        } catch (Exception e) {
            log.error("获取知识库详情失败 datasetId={}", datasetId, e);
            throw new BusinessException("api_call_failed", "获取知识库详情失败: " + e.getMessage());
        }
    }

    @Override
    public DocumentListResponse listDocuments(String datasetId, DocumentListQuery query) {
        String apiKey = getKnowledgeApiKey();
        try {
            DocumentListResponse resp = documentClient.listDocumentsBlocking(apiKey, datasetId, query != null ? query : new DocumentListQuery());
            return resp != null ? resp : new DocumentListResponse();
        } catch (Exception e) {
            log.error("获取知识库文档列表失败 datasetId={}", datasetId, e);
            throw new BusinessException("api_call_failed", "获取知识库文档列表失败: " + e.getMessage());
        }
    }

    @Override
    public SegmentListResponse listSegments(String datasetId, String documentId, SegmentListQuery query) {
        String apiKey = getKnowledgeApiKey();
        try {
            SegmentListResponse resp = segmentClient.listSegmentsBlocking(apiKey, datasetId, documentId, query != null ? query : new SegmentListQuery());
            return resp != null ? resp : new SegmentListResponse();
        } catch (Exception e) {
            log.error("获取文档段落列表失败 datasetId={}, documentId={}", datasetId, documentId, e);
            throw new BusinessException("api_call_failed", "获取文档段落列表失败: " + e.getMessage());
        }
    }

    private String getKnowledgeApiKey() {
        if (knowledgeApiKey == null || knowledgeApiKey.trim().isEmpty()) {
            throw new BusinessException("bad_request", "未配置知识库统一 API Key，请在 dify.api.knowledge-api-key 或环境变量 DIFY_KNOWLEDGE_API_KEY 中配置");
        }
        return knowledgeApiKey.trim();
    }
}
