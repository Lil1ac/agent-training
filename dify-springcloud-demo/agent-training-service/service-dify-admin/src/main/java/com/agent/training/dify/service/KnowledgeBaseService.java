package com.agent.training.dify.service;

import com.dify.infra.app.knowledge.dataset.dto.Dataset;
import com.dify.infra.app.knowledge.dataset.dto.DatasetListQuery;
import com.dify.infra.app.knowledge.document.dto.DocumentListQuery;
import com.dify.infra.app.knowledge.document.dto.DocumentListResponse;
import com.dify.infra.app.knowledge.segment.dto.SegmentListQuery;
import com.dify.infra.app.knowledge.segment.dto.SegmentListResponse;

import java.util.List;

public interface KnowledgeBaseService {

    /** 使用统一配置的 knowledge-api-key，与任务无关 */
    List<Dataset> listDatasets(DatasetListQuery query);

    Dataset getDataset(String datasetId);

    /** 获取知识库下的文档列表（只读，供实训中查看知识库内容） */
    DocumentListResponse listDocuments(String datasetId, DocumentListQuery query);

    /** 获取文档下的段落列表（只读，供实训中查看知识库内容） */
    SegmentListResponse listSegments(String datasetId, String documentId, SegmentListQuery query);
}
