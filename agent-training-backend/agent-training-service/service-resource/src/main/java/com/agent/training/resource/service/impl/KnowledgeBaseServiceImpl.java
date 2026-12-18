package com.agent.training.resource.service.impl;

import com.agent.training.resource.knowledge.view.Dataset;
import com.agent.training.common.model.PageResult;
import com.agent.training.resource.knowledge.view.Document;
import com.fasterxml.jackson.databind.JsonNode;
import com.agent.training.common.exception.BusinessException;
import com.agent.training.resource.entity.StudentDataset;
import com.agent.training.resource.entity.StudentDatasetDocument;
import com.agent.training.resource.knowledge.*;
import com.agent.training.resource.mapper.StudentDatasetDocumentMapper;
import com.agent.training.resource.mapper.StudentDatasetMapper;
import com.agent.training.resource.service.KnowledgeBaseService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 元数据、正文和分段预览均读取平台保存的版本。 */
@Service
@RequiredArgsConstructor
public class KnowledgeBaseServiceImpl implements KnowledgeBaseService {
    private final KnowledgeSyncStore sync;
    private final StudentDatasetDocumentMapper documents;
    private final KnowledgeDocumentViewMapper documentViews;
    private final StudentDatasetMapper datasets;
    private final KnowledgeContentStore contents;

    @Override
    public Dataset getDataset(String datasetId) {
        var local = datasets.selectOne(new LambdaQueryWrapper<StudentDataset>().eq(StudentDataset::getDatasetId, datasetId)
                .exists("SELECT 1 FROM knowledge_dataset_configuration c WHERE c.dataset_id=student_dataset.dataset_id").last("LIMIT 1"));
        if (local == null) throw new BusinessException(404, "未找到平台知识库");
        return documentViews.toDataset(local);
    }

    @Override
    public PageResult<Document> listDocuments(String datasetId, Query query) {
        getDataset(datasetId);
        var criteria = new LambdaQueryWrapper<StudentDatasetDocument>().eq(StudentDatasetDocument::getDatasetId, datasetId);
        if (query.keyword() != null && !query.keyword().isBlank()) {
            criteria.like(StudentDatasetDocument::getFileName, query.keyword());
        }
        long total = documents.selectCount(criteria);
        criteria.orderByDesc(StudentDatasetDocument::getCreatedAt)
                .orderByAsc(StudentDatasetDocument::getDocumentId)
                .last("LIMIT " + query.size() + " OFFSET " + (long) (query.page() - 1) * query.size());
        var rows = documents.selectList(criteria);
        sync.attachDocumentStatus(datasetId, rows);
        var items = rows.stream().map(documentViews::toDocument).toList();
        return new PageResult<>(items, total, query.page(), query.size());
    }

    @Override
    public PageResult<JsonNode> listSegments(String datasetId, String documentId, Query query) {
        var job = sync.find("document", documentId);
        if (job == null || !datasetId.equals(job.datasetId()) || job.deleted()) {
            throw new BusinessException(404, "未找到平台文档");
        }
        return contents.preview(datasetId, documentId, query.page(), query.size());
    }
}
