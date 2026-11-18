package com.agent.training.dify.service.impl;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.dify.entity.StudentDataset;
import com.agent.training.dify.entity.StudentDatasetDocument;
import com.agent.training.dify.knowledge.*;
import com.agent.training.dify.mapper.StudentDatasetDocumentMapper;
import com.agent.training.dify.mapper.StudentDatasetMapper;
import com.agent.training.dify.service.KnowledgeBaseService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.dify.infra.app.knowledge.dataset.dto.*;
import com.dify.infra.app.knowledge.document.dto.*;
import com.dify.infra.app.knowledge.segment.dto.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import java.util.List;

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
    public List<Dataset> listDatasets(DatasetListQuery query) {
        var criteria = new LambdaQueryWrapper<StudentDataset>()
                .exists("SELECT 1 FROM knowledge_dataset_configuration c WHERE c.dataset_id=student_dataset.dataset_id");
        if (query != null && query.getKeyword() != null && !query.getKeyword().isBlank()) criteria.like(StudentDataset::getDatasetName, query.getKeyword());
        int page = query == null || query.getPage() == null ? 1 : Math.max(1, query.getPage());
        int limit = query == null || query.getLimit() == null ? 20 : Math.min(100, Math.max(1, query.getLimit()));
        criteria.orderByDesc(StudentDataset::getUpdatedAt).last("LIMIT " + limit + " OFFSET " + (long) (page - 1) * limit);
        return datasets.selectList(criteria).stream().map(documentViews::toDataset).toList();
    }

    @Override
    public Dataset getDataset(String datasetId) {
        var local = datasets.selectOne(new LambdaQueryWrapper<StudentDataset>().eq(StudentDataset::getDatasetId, datasetId)
                .exists("SELECT 1 FROM knowledge_dataset_configuration c WHERE c.dataset_id=student_dataset.dataset_id").last("LIMIT 1"));
        if (local == null) throw new BusinessException(404, "未找到平台知识库");
        return documentViews.toDataset(local);
    }

    @Override
    public DocumentListResponse listDocuments(String datasetId, DocumentListQuery query) {
        getDataset(datasetId);
        int page = query == null || query.getPage() == null ? 1 : Math.max(1, query.getPage());
        int limit = query == null || query.getLimit() == null ? 20 : Math.min(100, Math.max(1, query.getLimit()));
        var criteria = new LambdaQueryWrapper<StudentDatasetDocument>().eq(StudentDatasetDocument::getDatasetId, datasetId);
        if (query != null && query.getKeyword() != null && !query.getKeyword().isBlank()) criteria.like(StudentDatasetDocument::getFileName, query.getKeyword());
        long total = documents.selectCount(criteria);
        criteria.orderByDesc(StudentDatasetDocument::getCreatedAt).last("LIMIT " + limit + " OFFSET " + (long) (page - 1) * limit);
        var response = new DocumentListResponse();
        response.setData(documents.selectList(criteria).stream().map(documentViews::toDocument).toList());
        response.setPage(page); response.setLimit(limit); response.setTotal((int) Math.min(Integer.MAX_VALUE, total));
        response.setHasMore((long) page * limit < total);
        return response;
    }

    @Override
    public SegmentListResponse listSegments(String datasetId, String documentId, SegmentListQuery query) {
        var job = sync.find("document", documentId);
        if (job == null || !datasetId.equals(job.datasetId()) || job.deleted()) throw new BusinessException(404, "未找到平台文档");
        int page = query == null || query.getPage() == null ? 1 : Math.max(1, query.getPage());
        int limit = query == null || query.getLimit() == null ? 20 : Math.min(100, Math.max(1, query.getLimit()));
        return contents.preview(datasetId, documentId, page, limit);
    }
}
