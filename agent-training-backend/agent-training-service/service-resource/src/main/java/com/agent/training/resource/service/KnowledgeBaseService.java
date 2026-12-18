package com.agent.training.resource.service;

import com.agent.training.resource.knowledge.view.Dataset;
import com.agent.training.common.model.PageResult;
import com.agent.training.resource.knowledge.view.Document;
import com.fasterxml.jackson.databind.JsonNode;

public interface KnowledgeBaseService {
    /** 两个预览接口使用相同的页码与页大小，避免将客户端数值直接用于 SQL 偏移。 */
    record Query(String keyword, Integer page, Integer size) {
        public Query {
            page = page == null ? 1 : Math.max(1, page);
            size = size == null ? 20 : Math.max(1, Math.min(100, size));
        }
    }

    Dataset getDataset(String datasetId);

    PageResult<Document> listDocuments(String datasetId, Query query);

    PageResult<JsonNode> listSegments(String datasetId, String documentId, Query query);
}
