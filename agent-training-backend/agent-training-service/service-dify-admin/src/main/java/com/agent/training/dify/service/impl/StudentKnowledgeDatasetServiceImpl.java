package com.agent.training.dify.service.impl;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.dify.dto.CreateStudentDatasetRequest;
import com.agent.training.dify.dto.StudentDocumentUploadOptions;
import com.agent.training.dify.dto.StudentDatasetVO;
import com.agent.training.dify.entity.StudentDataset;
import com.agent.training.dify.entity.StudentDatasetDocument;
import com.agent.training.dify.mapper.StudentDatasetDocumentMapper;
import com.agent.training.dify.mapper.StudentDatasetMapper;
import com.agent.training.dify.service.StudentKnowledgeDatasetService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.dify.infra.app.core.DifyAppApiException;
import com.dify.infra.app.knowledge.dataset.client.DifyAppDatasetClient;
import com.dify.infra.app.knowledge.dataset.dto.CreateDatasetRequest;
import com.dify.infra.app.knowledge.dataset.dto.Dataset;
import com.dify.infra.app.knowledge.dataset.dto.RetrievalModel;
import com.dify.infra.app.knowledge.document.client.DifyAppDocumentClient;
import com.dify.infra.app.knowledge.document.dto.CreateDocumentByFileRequest;
import com.dify.infra.app.knowledge.document.dto.Document;
import com.dify.infra.app.knowledge.document.dto.DocumentCreationResponse;
import com.dify.infra.app.knowledge.document.dto.IndexingStatus;
import com.dify.infra.app.knowledge.document.dto.IndexingStatusResponse;
import com.dify.infra.app.knowledge.document.dto.ProcessRule;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Service
@Slf4j
@RequiredArgsConstructor
public class StudentKnowledgeDatasetServiceImpl implements StudentKnowledgeDatasetService {

    private static final long MAX_UPLOAD_BYTES = 10L * 1024 * 1024;
    private static final Set<String> SUPPORTED_EXTENSIONS = Set.of("pdf", "docx", "txt", "md");
    private static final Set<String> INDEXING_TECHNIQUES = Set.of("high_quality", "economy");
    private static final Set<String> DOC_FORMS = Set.of("text_model", "hierarchical_model", "qa_model");
    private static final Set<String> PROCESS_RULE_MODES = Set.of("automatic", "custom", "hierarchical");
    private static final Set<String> PARENT_MODES = Set.of("full-doc", "paragraph");
    private static final int MAX_SEGMENT_TOKENS = 4000;

    private final StudentDatasetMapper datasetMapper;
    private final StudentDatasetDocumentMapper documentMapper;
    private final DifyAppDatasetClient datasetClient;
    private final DifyAppDocumentClient documentClient;

    @Value("${dify.api.knowledge-api-key:}")
    private String knowledgeApiKey;

    @Override
    public List<StudentDatasetVO> listAvailableDatasets(UUID userId, UUID taskId) {
        if (userId == null) throw new BusinessException("bad_request", "userId 不能为空");
        LambdaQueryWrapper<StudentDataset> wrapper = new LambdaQueryWrapper<StudentDataset>()
                .and(w -> w.eq(StudentDataset::getUserId, userId)
                        .or()
                        .eq(StudentDataset::getVisibility, StudentDataset.VISIBILITY_TEACHER_SHARED))
                .orderByDesc(StudentDataset::getUpdatedAt);
        List<StudentDataset> rows = datasetMapper.selectList(wrapper);
        return rows.stream().map(this::toVO).toList();
    }

    @Override
    @Transactional
    public StudentDataset createDataset(UUID userId, CreateStudentDatasetRequest request) {
        if (userId == null) throw new BusinessException("bad_request", "userId 不能为空");
        String name = request != null ? trimToNull(request.getName()) : null;
        if (name == null) throw new BusinessException("bad_request", "Dataset 名称不能为空");
        ensureStudentDatasetNameNotExists(userId, name);

        Dataset created = createDifyDatasetWithUniqueName(userId, name, request.getDescription());
        if (created == null || trimToNull(created.getId()) == null) {
            throw new BusinessException("api_call_failed", "Dify 创建 Dataset 未返回 dataset_id");
        }

        StudentDataset row = new StudentDataset();
        row.setId(UUID.randomUUID());
        row.setUserId(userId);
        row.setDatasetId(created.getId());
        // Dify 名称为 workspace 全局唯一，可能自动追加后缀；平台侧保留学生输入的展示名。
        row.setDatasetName(name);
        row.setDescription(created.getDescription() != null ? created.getDescription() : request.getDescription());
        row.setSourceTaskId(request.getSourceTaskId());
        row.setVisibility(StudentDataset.VISIBILITY_PRIVATE);
        datasetMapper.insert(row);
        return row;
    }

    private void ensureStudentDatasetNameNotExists(UUID userId, String name) {
        StudentDataset existing = datasetMapper.selectOne(new LambdaQueryWrapper<StudentDataset>()
                .eq(StudentDataset::getUserId, userId)
                .eq(StudentDataset::getDatasetName, name)
                .last("LIMIT 1"));
        if (existing != null) {
            throw new BusinessException("dataset_name_duplicate", "你已经有同名 Dataset，请换一个名称");
        }
    }

    private Dataset createDifyDatasetWithUniqueName(UUID userId, String displayName, String description) {
        try {
            return datasetClient.createDatasetBlocking(getKnowledgeApiKey(), buildCreateDatasetRequest(displayName, description));
        } catch (DifyAppApiException e) {
            if (!isDifyDatasetNameDuplicate(e)) {
                throw e;
            }
            String difyUniqueName = displayName + "-" + userId.toString().substring(0, 8) + "-" + Long.toString(System.currentTimeMillis(), 36);
            log.info("Dify Dataset 名称已存在，使用唯一名称重试创建 userId={}, displayName={}", userId, displayName);
            return datasetClient.createDatasetBlocking(getKnowledgeApiKey(), buildCreateDatasetRequest(difyUniqueName, description));
        }
    }

    private CreateDatasetRequest buildCreateDatasetRequest(String name, String description) {
        CreateDatasetRequest difyRequest = new CreateDatasetRequest();
        difyRequest.setName(name);
        difyRequest.setDescription(description);
        difyRequest.setPermission("only_me");
        difyRequest.setProvider("vendor");
        difyRequest.setIndexingTechnique("high_quality");
        difyRequest.setRetrievalModel(buildDefaultRetrievalModel());
        return difyRequest;
    }

    private boolean isDifyDatasetNameDuplicate(DifyAppApiException e) {
        return e.getHttpStatus() == 409
                && e.getResponseBody() != null
                && e.getResponseBody().contains("dataset_name_duplicate");
    }

    @Override
    @Transactional
    public StudentDatasetDocument uploadDocument(
            UUID userId,
            String datasetId,
            MultipartFile file,
            StudentDocumentUploadOptions options) {
        StudentDataset dataset = getWritableDataset(userId, datasetId);
        validateUploadFile(file);

        try {
            CreateDocumentByFileRequest request = buildDocumentUploadRequest(file.getOriginalFilename(), options);

            DocumentCreationResponse response = documentClient.createDocumentByFileBlocking(
                    getKnowledgeApiKey(),
                    dataset.getDatasetId(),
                    new NamedByteArrayResource(file.getBytes(), file.getOriginalFilename()),
                    request);

            Document difyDocument = response != null ? response.getDocument() : null;
            StudentDatasetDocument row = new StudentDatasetDocument();
            row.setId(UUID.randomUUID());
            row.setUserId(userId);
            row.setDatasetId(dataset.getDatasetId());
            row.setDocumentId(difyDocument != null ? difyDocument.getId() : null);
            row.setBatch(response != null ? response.getBatch() : null);
            row.setFileName(file.getOriginalFilename());
            row.setIndexingStatus(difyDocument != null ? difyDocument.getIndexingStatus() : null);
            documentMapper.insert(row);
            return row;
        } catch (IOException e) {
            throw new BusinessException("bad_request", "读取上传文件失败: " + e.getMessage());
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("上传学生 Dataset 文档失败 datasetId={}, userId={}", datasetId, userId, e);
            throw new BusinessException("api_call_failed", "上传文档到 Dify 失败: " + e.getMessage());
        }
    }

    private CreateDocumentByFileRequest buildDocumentUploadRequest(
            String filename,
            StudentDocumentUploadOptions options) {
        CreateDocumentByFileRequest request = new CreateDocumentByFileRequest();
        request.setName(filename);
        request.setIndexingTechnique(optionalEnum(
                options != null ? options.getIndexingTechnique() : null,
                "high_quality",
                INDEXING_TECHNIQUES,
                "索引方式"));
        String processRuleMode = optionalEnum(
                options != null ? options.getProcessRuleMode() : null,
                "automatic",
                PROCESS_RULE_MODES,
                "处理规则");
        String defaultDocForm = "hierarchical".equals(processRuleMode) ? "hierarchical_model" : "text_model";
        String docForm = optionalEnum(
                options != null ? options.getDocForm() : null,
                defaultDocForm,
                DOC_FORMS,
                "文档形态");
        if ("hierarchical".equals(processRuleMode) != "hierarchical_model".equals(docForm)) {
            throw new BusinessException("bad_request", "父子分段规则必须与父子文档形态同时使用");
        }
        request.setDocForm(docForm);
        request.setDocLanguage(options != null && trimToNull(options.getDocLanguage()) != null
                ? options.getDocLanguage().trim()
                : "Chinese");
        request.setRetrievalModel(buildDefaultRetrievalModel());
        request.setProcessRule(buildProcessRule(processRuleMode, options));
        return request;
    }

    private ProcessRule buildProcessRule(String mode, StudentDocumentUploadOptions options) {
        ProcessRule processRule = new ProcessRule();
        processRule.setMode(mode);
        if ("automatic".equals(mode)) {
            return processRule;
        }

        ProcessRule.ProcessRuleRules rules = new ProcessRule.ProcessRuleRules();
        rules.setPreProcessingRules(List.of(
                preprocessingRule("remove_extra_spaces", options != null ? options.getRemoveExtraSpaces() : null, true),
                preprocessingRule("remove_urls_emails", options != null ? options.getRemoveUrlsEmails() : null, false),
                preprocessingRule("remove_stopwords", options != null ? options.getRemoveStopwords() : null, false)));

        int maxTokens = optionalInt(options != null ? options.getMaxTokens() : null, 500, 1, MAX_SEGMENT_TOKENS, "最大分段长度");
        int chunkOverlap = optionalInt(options != null ? options.getChunkOverlap() : null, 50, 0, MAX_SEGMENT_TOKENS, "分段重叠长度");
        validateOverlap(chunkOverlap, maxTokens, "分段重叠长度");
        ProcessRule.SegmentationRule segmentation = new ProcessRule.SegmentationRule();
        segmentation.setSeparator(normalizeSeparator(options != null ? options.getSeparator() : null, "\n"));
        segmentation.setMaxTokens(maxTokens);
        segmentation.setChunkOverlap(chunkOverlap);
        rules.setSegmentation(segmentation);

        if ("hierarchical".equals(mode)) {
            rules.setParentMode(optionalEnum(
                    options != null ? options.getParentMode() : null,
                    "paragraph",
                    PARENT_MODES,
                    "父分段模式"));
            int childMaxTokens = optionalInt(
                    options != null ? options.getSubchunkMaxTokens() : null,
                    200,
                    1,
                    MAX_SEGMENT_TOKENS,
                    "子分段最大长度");
            int childOverlap = optionalInt(
                    options != null ? options.getSubchunkOverlap() : null,
                    20,
                    0,
                    MAX_SEGMENT_TOKENS,
                    "子分段重叠长度");
            validateOverlap(childOverlap, childMaxTokens, "子分段重叠长度");
            ProcessRule.SubChunkSegmentationRule subchunk = new ProcessRule.SubChunkSegmentationRule();
            subchunk.setSeparator(normalizeSeparator(options != null ? options.getSubchunkSeparator() : null, "\n"));
            subchunk.setMaxTokens(childMaxTokens);
            subchunk.setChunkOverlap(childOverlap);
            rules.setSubchunkSegmentation(subchunk);
        }
        processRule.setRules(rules);
        return processRule;
    }

    private ProcessRule.PreprocessingRule preprocessingRule(String id, Boolean configured, boolean defaultValue) {
        ProcessRule.PreprocessingRule rule = new ProcessRule.PreprocessingRule();
        rule.setId(id);
        rule.setEnabled(configured != null ? configured : defaultValue);
        return rule;
    }

    private String optionalEnum(String configured, String defaultValue, Set<String> allowed, String label) {
        String value = trimToNull(configured);
        if (value == null) return defaultValue;
        if (!allowed.contains(value)) {
            throw new BusinessException("bad_request", label + "不受支持");
        }
        return value;
    }

    private int optionalInt(Integer configured, int defaultValue, int min, int max, String label) {
        int value = configured != null ? configured : defaultValue;
        if (value < min || value > max) {
            throw new BusinessException("bad_request", label + "必须在 " + min + " 到 " + max + " 之间");
        }
        return value;
    }

    private void validateOverlap(int overlap, int maxTokens, String label) {
        if (overlap >= maxTokens) {
            throw new BusinessException("bad_request", label + "必须小于最大分段长度");
        }
    }

    private String normalizeSeparator(String configured, String defaultValue) {
        String separator = trimToNull(configured);
        if (separator == null) return defaultValue;
        return separator
                .replace("\\r\\n", "\r\n")
                .replace("\\n", "\n")
                .replace("\\t", "\t");
    }

    @Override
    public List<StudentDatasetDocument> listUploadRecords(UUID userId, String datasetId) {
        assertReadable(userId, datasetId);
        return documentMapper.selectList(new LambdaQueryWrapper<StudentDatasetDocument>()
                .eq(StudentDatasetDocument::getUserId, userId)
                .eq(StudentDatasetDocument::getDatasetId, datasetId)
                .orderByDesc(StudentDatasetDocument::getCreatedAt));
    }

    @Override
    @Transactional
    public void deleteDataset(UUID userId, String datasetId) {
        StudentDataset dataset = getWritableDataset(userId, datasetId);
        try {
            datasetClient.deleteDatasetBlocking(getKnowledgeApiKey(), dataset.getDatasetId());
        } catch (DifyAppApiException e) {
            if (e.getHttpStatus() != 404) {
                throw e;
            }
            log.warn("Dify Dataset 已不存在，继续清理平台映射 datasetId={}, userId={}", datasetId, userId);
        }
        documentMapper.delete(new LambdaQueryWrapper<StudentDatasetDocument>()
                .eq(StudentDatasetDocument::getUserId, userId)
                .eq(StudentDatasetDocument::getDatasetId, dataset.getDatasetId()));
        datasetMapper.deleteById(dataset.getId());
    }

    @Override
    @Transactional
    public void deleteDocument(UUID userId, String datasetId, String documentId) {
        StudentDataset dataset = getWritableDataset(userId, datasetId);
        if (trimToNull(documentId) == null) throw new BusinessException("bad_request", "documentId 不能为空");
        StudentDatasetDocument localDocument = documentMapper.selectOne(new LambdaQueryWrapper<StudentDatasetDocument>()
                .eq(StudentDatasetDocument::getUserId, userId)
                .eq(StudentDatasetDocument::getDatasetId, dataset.getDatasetId())
                .eq(StudentDatasetDocument::getDocumentId, documentId)
                .last("LIMIT 1"));
        if (localDocument == null) {
            throw new BusinessException("not_found", "未找到该文档上传记录");
        }
        try {
            documentClient.deleteDocumentBlocking(getKnowledgeApiKey(), dataset.getDatasetId(), documentId);
        } catch (DifyAppApiException e) {
            if (e.getHttpStatus() != 404) {
                throw e;
            }
            log.warn("Dify 文档已不存在，继续清理平台上传记录 datasetId={}, documentId={}, userId={}",
                    datasetId, documentId, userId);
        }
        documentMapper.deleteById(localDocument.getId());
    }

    @Override
    @Transactional
    public IndexingStatusResponse getIndexingStatus(UUID userId, String datasetId, String batch) {
        assertReadable(userId, datasetId);
        if (trimToNull(batch) == null) throw new BusinessException("bad_request", "batch 不能为空");

        StudentDatasetDocument localDocument = documentMapper.selectOne(new LambdaQueryWrapper<StudentDatasetDocument>()
                .eq(StudentDatasetDocument::getUserId, userId)
                .eq(StudentDatasetDocument::getDatasetId, datasetId)
                .eq(StudentDatasetDocument::getBatch, batch)
                .last("LIMIT 1"));
        if (localDocument == null) {
            throw new BusinessException("not_found", "未找到该上传批次");
        }

        IndexingStatusResponse response = documentClient.getIndexingStatusBlocking(getKnowledgeApiKey(), datasetId, batch);
        IndexingStatus first = response != null && response.getData() != null && !response.getData().isEmpty()
                ? response.getData().get(0)
                : null;
        if (first != null && first.getIndexingStatus() != null) {
            localDocument.setIndexingStatus(first.getIndexingStatus());
            documentMapper.updateById(localDocument);
        }
        return response != null ? response : new IndexingStatusResponse();
    }

    @Override
    public void assertReadable(UUID userId, String datasetId) {
        if (userId == null) throw new BusinessException("bad_request", "userId 不能为空");
        if (trimToNull(datasetId) == null) throw new BusinessException("bad_request", "datasetId 不能为空");
        StudentDataset row = datasetMapper.selectOne(new LambdaQueryWrapper<StudentDataset>()
                .eq(StudentDataset::getDatasetId, datasetId)
                .and(w -> w.eq(StudentDataset::getUserId, userId)
                        .or()
                        .eq(StudentDataset::getVisibility, StudentDataset.VISIBILITY_TEACHER_SHARED))
                .last("LIMIT 1"));
        if (row == null) {
            throw new BusinessException("forbidden", "无权访问该 Dataset");
        }
    }

    private StudentDataset getWritableDataset(UUID userId, String datasetId) {
        if (userId == null) throw new BusinessException("bad_request", "userId 不能为空");
        if (trimToNull(datasetId) == null) throw new BusinessException("bad_request", "datasetId 不能为空");
        StudentDataset row = datasetMapper.selectOne(new LambdaQueryWrapper<StudentDataset>()
                .eq(StudentDataset::getUserId, userId)
                .eq(StudentDataset::getDatasetId, datasetId)
                .last("LIMIT 1"));
        if (row == null || !StudentDataset.VISIBILITY_PRIVATE.equals(row.getVisibility())) {
            throw new BusinessException("forbidden", "无权向该 Dataset 上传文档");
        }
        return row;
    }

    private void validateUploadFile(MultipartFile file) {
        if (file == null || file.isEmpty()) throw new BusinessException("bad_request", "上传文件不能为空");
        if (file.getSize() > MAX_UPLOAD_BYTES) throw new BusinessException("bad_request", "上传文件不能超过 10MB");
        String filename = trimToNull(file.getOriginalFilename());
        if (filename == null) throw new BusinessException("bad_request", "文件名不能为空");
        int dot = filename.lastIndexOf('.');
        String ext = dot >= 0 ? filename.substring(dot + 1).toLowerCase(Locale.ROOT) : "";
        if (!SUPPORTED_EXTENSIONS.contains(ext)) {
            throw new BusinessException("bad_request", "仅支持 pdf、docx、txt、md 文件");
        }
    }

    private StudentDatasetVO toVO(StudentDataset row) {
        StudentDatasetVO vo = new StudentDatasetVO();
        vo.setId(row.getDatasetId());
        vo.setName(row.getDatasetName());
        vo.setDescription(row.getDescription());
        vo.setVisibility(row.getVisibility());
        vo.setSourceTaskId(row.getSourceTaskId());
        return vo;
    }

    private String getKnowledgeApiKey() {
        String key = trimToNull(knowledgeApiKey);
        if (key == null) {
            throw new BusinessException("bad_request", "未配置知识库统一 API Key，请配置 DIFY_KNOWLEDGE_API_KEY");
        }
        return key;
    }

    private RetrievalModel buildDefaultRetrievalModel() {
        RetrievalModel retrievalModel = new RetrievalModel();
        // 对齐 Dify DocumentService.save_document_with_dataset_id 中 high_quality 的默认检索配置。
        retrievalModel.setSearchMethod("semantic_search");
        retrievalModel.setRerankingEnable(false);
        RetrievalModel.RerankingModelConfig rerankingModel = new RetrievalModel.RerankingModelConfig();
        rerankingModel.setRerankingProviderName("");
        rerankingModel.setRerankingModelName("");
        retrievalModel.setRerankingModel(rerankingModel);
        retrievalModel.setTopK(4);
        retrievalModel.setScoreThresholdEnabled(false);
        return retrievalModel;
    }

    private static String trimToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static final class NamedByteArrayResource extends ByteArrayResource {
        private final String filename;

        private NamedByteArrayResource(byte[] byteArray, String filename) {
            super(byteArray);
            this.filename = filename;
        }

        @Override
        public String getFilename() {
            return filename;
        }
    }
}
