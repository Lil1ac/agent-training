package com.agent.training.dify.controller;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.dify.dto.CreateStudentDatasetRequest;
import com.agent.training.dify.dto.StudentDocumentUploadOptions;
import com.agent.training.dify.dto.StudentDatasetVO;
import com.agent.training.dify.entity.StudentDataset;
import com.agent.training.dify.entity.StudentDatasetDocument;
import com.agent.training.dify.service.KnowledgeBaseService;
import com.agent.training.dify.service.StudentKnowledgeDatasetService;
import com.dify.infra.app.knowledge.dataset.dto.Dataset;
import com.dify.infra.app.knowledge.dataset.dto.DatasetListQuery;
import com.dify.infra.app.knowledge.document.dto.DocumentListQuery;
import com.dify.infra.app.knowledge.document.dto.DocumentListResponse;
import com.dify.infra.app.knowledge.document.dto.IndexingStatusResponse;
import com.dify.infra.app.knowledge.segment.dto.SegmentListQuery;
import com.dify.infra.app.knowledge.segment.dto.SegmentListResponse;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/knowledge")
@RequiredArgsConstructor
@Slf4j
@Tag(name = "知识库管理", description = "知识库数据集、文档、段落查询")
public class KnowledgeBaseController {

    private final KnowledgeBaseService knowledgeBaseService;
    private final StudentKnowledgeDatasetService studentKnowledgeDatasetService;
    private final ObjectMapper objectMapper;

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

    @Operation(summary = "学生可用 Dataset 列表")
    @GetMapping("/student/datasets")
    public List<StudentDatasetVO> listStudentDatasets(
            @RequestParam("userId") UUID userId,
            @RequestParam(value = "taskId", required = false) UUID taskId) {
        return studentKnowledgeDatasetService.listAvailableDatasets(userId, taskId);
    }

    @Operation(summary = "学生创建 Dataset")
    @PostMapping("/student/datasets")
    public StudentDataset createStudentDataset(
            @RequestParam("userId") UUID userId,
            @RequestBody CreateStudentDatasetRequest request) {
        return studentKnowledgeDatasetService.createDataset(userId, request);
    }

    @Operation(summary = "学生上传 Dataset 文档")
    @PostMapping("/student/datasets/{datasetId}/documents/upload")
    public StudentDatasetDocument uploadStudentDocument(
            @PathVariable String datasetId,
            @RequestParam("userId") UUID userId,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "options", required = false) String optionsJson) {
        return studentKnowledgeDatasetService.uploadDocument(userId, datasetId, file, parseUploadOptions(optionsJson));
    }

    @Operation(summary = "学生 Dataset 上传记录")
    @GetMapping("/student/datasets/{datasetId}/documents/uploads")
    public List<StudentDatasetDocument> listStudentUploadRecords(
            @PathVariable String datasetId,
            @RequestParam("userId") UUID userId) {
        return studentKnowledgeDatasetService.listUploadRecords(userId, datasetId);
    }

    @Operation(summary = "学生删除自己的 Dataset")
    @DeleteMapping("/student/datasets/{datasetId}")
    public void deleteStudentDataset(
            @PathVariable String datasetId,
            @RequestParam("userId") UUID userId) {
        studentKnowledgeDatasetService.deleteDataset(userId, datasetId);
    }

    @Operation(summary = "学生删除自己 Dataset 中的文档")
    @DeleteMapping("/student/datasets/{datasetId}/documents/{documentId}")
    public void deleteStudentDocument(
            @PathVariable String datasetId,
            @PathVariable String documentId,
            @RequestParam("userId") UUID userId) {
        studentKnowledgeDatasetService.deleteDocument(userId, datasetId, documentId);
    }

    @Operation(summary = "查询学生上传文档索引状态")
    @GetMapping("/student/datasets/{datasetId}/documents/{batch}/indexing-status")
    public IndexingStatusResponse getStudentDocumentIndexingStatus(
            @PathVariable String datasetId,
            @PathVariable String batch,
            @RequestParam("userId") UUID userId) {
        return studentKnowledgeDatasetService.getIndexingStatus(userId, datasetId, batch);
    }

    /** 知识库文档列表（只读，供实训中查看知识库内容） */
    @Operation(summary = "获取知识库文档列表")
    @GetMapping("/datasets/{datasetId}/documents")
    public DocumentListResponse listDocuments(
            @PathVariable String datasetId,
            @RequestParam(value = "userId", required = false) UUID userId,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "page", required = false) Integer page,
            @RequestParam(value = "limit", required = false) Integer limit) {
        if (userId != null) {
            studentKnowledgeDatasetService.assertReadable(userId, datasetId);
        }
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
            @RequestParam(value = "userId", required = false) UUID userId,
            @RequestParam(value = "page", required = false) Integer page,
            @RequestParam(value = "limit", required = false) Integer limit) {
        if (userId != null) {
            studentKnowledgeDatasetService.assertReadable(userId, datasetId);
        }
        SegmentListQuery query = new SegmentListQuery();
        query.setPage(page);
        query.setLimit(limit);
        return knowledgeBaseService.listSegments(datasetId, documentId, query);
    }

    private StudentDocumentUploadOptions parseUploadOptions(String optionsJson) {
        if (optionsJson == null || optionsJson.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(optionsJson, StudentDocumentUploadOptions.class);
        } catch (JsonProcessingException e) {
            throw new BusinessException("bad_request", "上传高级配置格式无效");
        }
    }
}
