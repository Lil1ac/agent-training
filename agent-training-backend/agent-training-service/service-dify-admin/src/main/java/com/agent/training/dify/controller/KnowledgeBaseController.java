package com.agent.training.dify.controller;

import com.agent.training.dify.service.KnowledgeBaseService;
import com.dify.infra.app.knowledge.dataset.dto.Dataset;
import com.dify.infra.app.knowledge.dataset.dto.DatasetListQuery;
import com.dify.infra.app.knowledge.document.dto.DocumentListQuery;
import com.dify.infra.app.knowledge.document.dto.DocumentListResponse;
import com.dify.infra.app.knowledge.segment.dto.SegmentListQuery;
import com.dify.infra.app.knowledge.segment.dto.SegmentListResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/knowledge")
@RequiredArgsConstructor
@Slf4j
@Tag(name = "知识库管理", description = "知识库数据集、文档、段落查询")
public class KnowledgeBaseController {

    private final KnowledgeBaseService knowledgeBaseService;

    /** 知识库列表，使用统一配置的 API Key，与 taskId 无关 */
    @Operation(summary = "获取知识库列表")
    @GetMapping("/datasets")
    public List<Dataset> listDatasets(
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "page", required = false) Integer page,
            @RequestParam(value = "limit", required = false) Integer limit) {
        DatasetListQuery query = new DatasetListQuery();
        query.setKeyword(keyword);
        query.setPage(page);
        query.setLimit(limit);
        return knowledgeBaseService.listDatasets(query);
    }

    @Operation(summary = "获取知识库详情")
    @GetMapping("/datasets/{datasetId}")
    public Dataset getDataset(@PathVariable String datasetId) {
        return knowledgeBaseService.getDataset(datasetId);
    }

    /** 知识库文档列表（只读，供实训中查看知识库内容） */
    @Operation(summary = "获取知识库文档列表")
    @GetMapping("/datasets/{datasetId}/documents")
    public DocumentListResponse listDocuments(
            @PathVariable String datasetId,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "page", required = false) Integer page,
            @RequestParam(value = "limit", required = false) Integer limit) {
        DocumentListQuery query = new DocumentListQuery();
        query.setKeyword(keyword);
        query.setPage(page);
        query.setLimit(limit);
        return knowledgeBaseService.listDocuments(datasetId, query);
    }

    /** 文档段落列表（只读，供实训中查看知识库内容） */
    @Operation(summary = "获取文档段落列表")
    @GetMapping("/datasets/{datasetId}/documents/{documentId}/segments")
    public SegmentListResponse listSegments(
            @PathVariable String datasetId,
            @PathVariable String documentId,
            @RequestParam(value = "page", required = false) Integer page,
            @RequestParam(value = "limit", required = false) Integer limit) {
        SegmentListQuery query = new SegmentListQuery();
        query.setPage(page);
        query.setLimit(limit);
        return knowledgeBaseService.listSegments(datasetId, documentId, query);
    }
}
