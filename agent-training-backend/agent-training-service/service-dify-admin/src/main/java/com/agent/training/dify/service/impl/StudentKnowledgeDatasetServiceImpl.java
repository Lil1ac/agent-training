package com.agent.training.dify.service.impl;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.dify.archive.KnowledgeDocumentArchive;
import com.agent.training.dify.dto.CreateStudentDatasetRequest;
import com.agent.training.dify.dto.StudentDocumentUploadOptions;
import com.agent.training.dify.dto.StudentDatasetVO;
import com.agent.training.dify.entity.StudentDataset;
import com.agent.training.dify.entity.StudentDatasetDocument;
import com.agent.training.dify.mapper.StudentDatasetDocumentMapper;
import com.agent.training.dify.mapper.StudentDatasetMapper;
import com.agent.training.dify.service.StudentKnowledgeDatasetService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.dify.infra.app.knowledge.dataset.dto.CreateDatasetRequest;
import com.dify.infra.app.knowledge.dataset.dto.RetrievalModel;
import com.dify.infra.app.knowledge.document.dto.CreateDocumentByFileRequest;
import com.dify.infra.app.knowledge.document.dto.IndexingStatus;
import com.dify.infra.app.knowledge.document.dto.IndexingStatusResponse;
import com.dify.infra.app.knowledge.document.dto.ProcessRule;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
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
    private static final int MAX_DATASET_NAME_LENGTH = 40;
    private static final Set<String> SUPPORTED_EXTENSIONS = Set.of("pdf", "docx", "txt", "md");
    private static final Set<String> INDEXING_TECHNIQUES = Set.of("high_quality", "economy");
    private static final Set<String> DOC_FORMS = Set.of("text_model", "hierarchical_model", "qa_model");
    private static final Set<String> PROCESS_RULE_MODES = Set.of("automatic", "custom", "hierarchical");
    private static final Set<String> PARENT_MODES = Set.of("full-doc", "paragraph");
    private static final int MAX_SEGMENT_TOKENS = 4000;

    private final StudentDatasetMapper datasetMapper;
    private final StudentDatasetDocumentMapper documentMapper;
    private final KnowledgeDocumentArchive archive;
    private final com.agent.training.dify.knowledge.KnowledgeSyncStore sync;
    private final com.fasterxml.jackson.databind.ObjectMapper json;
    private final com.agent.training.dify.knowledge.KnowledgeConfigurationStore configurations;
    private final com.agent.training.model.client.PlatformModelClient models;
    private final com.agent.training.dify.knowledge.KnowledgeContentStore contents;

    @Override
    public List<StudentDatasetVO> listAvailableDatasets(UUID userId, UUID taskId) {
        if (userId == null) throw new BusinessException("bad_request", "userId 不能为空");
        LambdaQueryWrapper<StudentDataset> wrapper = new LambdaQueryWrapper<StudentDataset>()
                .exists("SELECT 1 FROM knowledge_dataset_configuration c WHERE c.dataset_id=student_dataset.dataset_id")
                .and(w -> w.eq(StudentDataset::getUserId, userId)
                        .or()
                        .eq(StudentDataset::getVisibility, StudentDataset.VISIBILITY_TEACHER_SHARED))
                .orderByDesc(StudentDataset::getUpdatedAt);
        List<StudentDataset> rows = datasetMapper.selectList(wrapper);
        return rows.stream().map(row -> toVO(userId, row)).toList();
    }

    @Override
    @Transactional
    public StudentDataset createDataset(UUID userId, CreateStudentDatasetRequest request) {
        if (userId == null) throw new BusinessException("bad_request", "userId 不能为空");
        String name = request != null ? trimToNull(request.getName()) : null;
        if (name == null) throw new BusinessException("bad_request", "Dataset 名称不能为空");
        if (name.codePointCount(0, name.length()) > MAX_DATASET_NAME_LENGTH) {
            throw new BusinessException("bad_request", "Dataset 名称不能超过 40 个字符");
        }
        ensureStudentDatasetNameNotExists(userId, name);
        var configuration = compileSettings(name, request.getDescription(), request.getSettings());

        // 平台编号在 Dify 离线时也能分配，原件、归属与同步任务属于同一个本地事务。
        StudentDataset row = new StudentDataset();
        row.setId(UUID.randomUUID());
        row.setUserId(userId);
        row.setDatasetId(row.getId().toString());
        row.setDatasetName(name);
        row.setDescription(request.getDescription());
        row.setSourceTaskId(request.getSourceTaskId());
        row.setVisibility(request.isSharedForGrading() ? StudentDataset.VISIBILITY_TEACHER_SHARED
                : StudentDataset.VISIBILITY_PRIVATE);
        datasetMapper.insert(row);
        configurations.create(row.getDatasetId(), configuration);
        sync.enqueue("dataset", row.getDatasetId(), row.getDatasetId(),
                json.createObjectNode().put("generation", 1).set("configuration", configuration.path("dataset")));
        row.setSyncStatus("PENDING");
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

    @Override
    @Transactional
    public StudentDatasetDocument uploadDocument(
            UUID userId,
            String datasetId,
            MultipartFile file,
            StudentDocumentUploadOptions options) {
        StudentDataset dataset = getWritableDataset(userId, datasetId);
        var configuration = configurations.get(datasetId);
        if (configuration.rebuilding()) throw new BusinessException("knowledge_rebuilding", "请等待重建完成后再上传新文件");
        validateUploadFile(file);

        try {
            var base = configuration.value().path("document");
            var request = options == null ? base.deepCopy() : json.<com.fasterxml.jackson.databind.JsonNode>valueToTree(
                    buildDocumentUploadRequest(file.getOriginalFilename(), options));
            if (options != null && options.getIndexingTechnique() != null
                    && !options.getIndexingTechnique().equals(base.path("indexing_technique").asText())) {
                throw new BusinessException("bad_request", "文件索引方式必须与知识库设置一致");
            }
            var effective = (com.fasterxml.jackson.databind.node.ObjectNode) request;
            if (!effective.path("doc_form").asText().equals(base.path("doc_form").asText())) {
                throw new BusinessException("bad_request", "文档形态必须与知识库设置一致，请先修改知识库配置");
            }
            for (String key : List.of("indexing_technique", "embedding_model", "embedding_model_provider", "retrieval_model")) {
                if (base.has(key)) effective.set(key, base.get(key)); else effective.remove(key);
            }
            effective.put("name", file.getOriginalFilename());
            byte[] contents = file.getBytes();

            StudentDatasetDocument row = new StudentDatasetDocument();
            row.setId(UUID.randomUUID());
            row.setUserId(userId);
            row.setDatasetId(dataset.getDatasetId());
            row.setDocumentId(row.getId().toString());
            row.setBatch(row.getId().toString());
            row.setFileName(file.getOriginalFilename());
            row.setIndexingStatus("waiting");
            documentMapper.insert(row);
            archive.saveOriginal(row.getDatasetId(), row.getDocumentId(),
                    row.getFileName(), file.getContentType(), contents);
            var payload = json.createObjectNode();
            payload.put("filename", row.getFileName());
            payload.put("mime_type", file.getContentType() == null ? "application/octet-stream" : file.getContentType());
            payload.put("generation", configuration.generation());
            payload.set("configuration", effective);
            sync.enqueue("document", row.getDocumentId(), row.getDatasetId(), payload);
            row.setSyncStatus("PENDING");
            return row;
        } catch (IOException e) {
            throw new BusinessException("bad_request", "读取上传文件失败");
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.warn("保存知识资料失败 datasetId={}, userId={}, cause={}", datasetId, userId, e.getClass().getSimpleName());
            throw new BusinessException("knowledge_save_failed", "资料保存失败，请稍后重试");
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
                .eq(StudentDatasetDocument::getDatasetId, datasetId)
                .orderByDesc(StudentDatasetDocument::getCreatedAt)).stream().peek(this::attachStatus).toList();
    }

    @Override
    @Transactional
    public void deleteDataset(UUID userId, String datasetId) {
        StudentDataset dataset = getWritableDataset(userId, datasetId);
        sync.delete("dataset", dataset.getDatasetId(), dataset.getDatasetId());
        for (var document : documentMapper.selectList(new LambdaQueryWrapper<StudentDatasetDocument>()
                .eq(StudentDatasetDocument::getDatasetId, datasetId))) {
            sync.delete("document", document.getDocumentId(), datasetId);
        }
        documentMapper.delete(new LambdaQueryWrapper<StudentDatasetDocument>()
                .eq(StudentDatasetDocument::getUserId, userId)
                .eq(StudentDatasetDocument::getDatasetId, dataset.getDatasetId()));
        archive.hideDataset(dataset.getDatasetId());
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
        sync.delete("document", documentId, datasetId);
        archive.hideDocument(dataset.getDatasetId(), documentId);
        documentMapper.deleteById(localDocument.getId());
    }

    @Override
    @Transactional
    public IndexingStatusResponse getIndexingStatus(UUID userId, String datasetId, String batch) {
        assertReadable(userId, datasetId);
        if (trimToNull(batch) == null) throw new BusinessException("bad_request", "batch 不能为空");

        StudentDatasetDocument localDocument = documentMapper.selectOne(new LambdaQueryWrapper<StudentDatasetDocument>()
                .eq(StudentDatasetDocument::getDatasetId, datasetId)
                .eq(StudentDatasetDocument::getBatch, batch)
                .last("LIMIT 1"));
        if (localDocument == null) {
            throw new BusinessException("not_found", "未找到该上传批次");
        }

        var job = sync.find("document", localDocument.getDocumentId());
        if (job != null) {
            IndexingStatus status = new IndexingStatus();
            status.setId(localDocument.getDocumentId());
            status.setIndexingStatus(localDocument.getIndexingStatus());
            IndexingStatusResponse local = new IndexingStatusResponse();
            local.setData(List.of(status));
            return local;
        }
        throw new BusinessException(404, "未找到平台上传任务");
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
        configurations.get(datasetId);
    }

    /** 单次查询校验所有引用，缺失、已删除和他人私有资源均拒绝。 */
    @Override
    public void assertReadableBatch(UUID userId, java.util.List<String> datasetIds) {
        if (userId == null || datasetIds == null || datasetIds.size() > 500) {
            throw new BusinessException("bad_request", "知识库授权参数无效");
        }
        var requested = new java.util.HashSet<>(datasetIds);
        if (requested.isEmpty()) return;
        if (requested.stream().anyMatch(id -> id == null || id.isBlank())) {
            throw new BusinessException("forbidden", "无权访问指定的知识库");
        }
        var rows = datasetMapper.selectList(new LambdaQueryWrapper<StudentDataset>()
                .in(StudentDataset::getDatasetId, requested)
                .and(w -> w.eq(StudentDataset::getUserId, userId)
                        .or().eq(StudentDataset::getVisibility, StudentDataset.VISIBILITY_TEACHER_SHARED)));
        var allowed = rows.stream().map(StudentDataset::getDatasetId).collect(java.util.stream.Collectors.toSet());
        if (!allowed.containsAll(requested)) {
            throw new BusinessException("forbidden", "无权访问指定的知识库");
        }
        sync.assertRunnable(requested);
    }

    private StudentDataset getWritableDataset(UUID userId, String datasetId) {
        if (userId == null) throw new BusinessException("bad_request", "userId 不能为空");
        if (trimToNull(datasetId) == null) throw new BusinessException("bad_request", "datasetId 不能为空");
        configurations.lock(datasetId);
        StudentDataset row = datasetMapper.selectOne(new LambdaQueryWrapper<StudentDataset>()
                .eq(StudentDataset::getUserId, userId)
                .eq(StudentDataset::getDatasetId, datasetId)
                .last("LIMIT 1"));
        if (row == null || !canManage(userId, row)) {
            throw new BusinessException("forbidden", "无权修改该知识库");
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

    private boolean canManage(UUID userId, StudentDataset row) {
        return userId.equals(row.getUserId()) && (StudentDataset.VISIBILITY_PRIVATE.equals(row.getVisibility())
                || StudentDataset.VISIBILITY_TEACHER_SHARED.equals(row.getVisibility())
                && com.agent.training.common.auth.RequestIdentity.current().isTeacher());
    }

    private StudentDatasetVO toVO(UUID userId, StudentDataset row) {
        StudentDatasetVO vo = new StudentDatasetVO();
        vo.setId(row.getDatasetId());
        vo.setName(row.getDatasetName());
        vo.setDescription(row.getDescription());
        vo.setVisibility(row.getVisibility());
        vo.setManageable(canManage(userId, row));
        vo.setSourceTaskId(row.getSourceTaskId());
        var job = sync.find("dataset", row.getDatasetId());
        vo.setSyncStatus(job == null ? "READY" : job.status());
        vo.setSyncError(job == null ? null : job.error());
        var configuration = configurations.get(row.getDatasetId());
        var documents = sync.forDataset(row.getDatasetId()).stream().filter(j -> j.kind().equals("document") && !j.deleted()).toList();
        vo.setGeneration(configuration.generation());
        vo.setRebuilding(configuration.rebuilding());
        vo.setTotalDocuments(documents.size());
        vo.setReadyDocuments((int) documents.stream().filter(j -> j.status().equals("READY")).count());
        vo.setDocumentCount(documents.size());
        // 库容器同步成功不等于已有可检索内容，尤其是首次解析/索引失败时。
        if (job != null && job.status().equals("READY") && vo.getReadyDocuments() == 0) {
            boolean failed = documents.stream().anyMatch(j -> j.status().equals("FAILED"));
            vo.setSyncStatus(documents.isEmpty() ? "EMPTY" : failed ? "FAILED" : "INDEXING");
            vo.setSyncError(failed ? "尚无就绪文档，解析或索引失败；已回存内容仍可查看，请重试同步" : null);
        }
        if (configuration.rebuilding()) {
            boolean failed = sync.forDataset(row.getDatasetId()).stream().anyMatch(j -> j.status().equals("FAILED"));
            vo.setSyncStatus(failed ? "FAILED" : "REBUILDING");
            vo.setSyncError(failed ? "重建过程中有资料同步失败，请重试或修改知识库配置" : null);
        }
        var cleanup = sync.forDataset(row.getDatasetId()).stream()
                .filter(j -> j.deleted() && !j.status().equals("DELETED")).toList();
        if (!cleanup.isEmpty()) {
            boolean failed = cleanup.stream().anyMatch(j -> j.status().equals("FAILED"));
            vo.setSyncStatus(failed ? "FAILED" : "DELETING");
            vo.setSyncError(failed ? "部分已删除资料尚未清理，请重试同步后再运行" : "正在清理已删除资料，完成后可继续运行");
        }
        return vo;
    }

    private void attachStatus(StudentDatasetDocument document) {
        var job = sync.find("document", document.getDocumentId());
        document.setSyncStatus(job == null ? "FAILED" : job.status());
        document.setSyncError(job == null ? null : job.error());
    }

    @Override
    @Transactional
    public void retryDataset(UUID userId, String datasetId) {
        getWritableDataset(userId, datasetId);
        var failed = sync.forDataset(datasetId).stream().filter(j -> j.status().equals("FAILED")).toList();
        if (failed.isEmpty()) throw new BusinessException("bad_request", "当前没有需要重试的知识库同步任务");
        failed.forEach(j -> sync.retry(j.kind(), j.sourceId()));
    }

    @Override
    @Transactional
    public void retryDocument(UUID userId, String datasetId, String documentId) {
        getWritableDataset(userId, datasetId);
        var job = sync.find("document", documentId);
        if (job == null || !datasetId.equals(job.datasetId())) throw new BusinessException(404, "未找到待同步文档");
        sync.retry("document", documentId);
    }

    @Override
    public com.agent.training.dify.dto.KnowledgeSettingsView getSettings(UUID userId, String datasetId) {
        assertReadable(userId, datasetId);
        var current = configurations.get(datasetId);
        var docs = sync.forDataset(datasetId).stream().filter(j -> j.kind().equals("document") && !j.deleted()).toList();
        return new com.agent.training.dify.dto.KnowledgeSettingsView(
                json.convertValue(current.value().path("settings"), com.agent.training.dify.dto.KnowledgeDatasetSettings.class),
                current.generation(), current.rebuilding(), docs.size(),
                (int) docs.stream().filter(j -> j.status().equals("READY")).count(),
                (int) docs.stream().filter(j -> j.status().equals("FAILED")).count());
    }

    @Override
    @Transactional
    public void saveSettings(UUID userId, String datasetId, com.agent.training.dify.dto.KnowledgeDatasetSettings settings) {
        var dataset = getWritableDataset(userId, datasetId);
        var compiled = compileSettings(dataset.getDatasetName(), dataset.getDescription(), settings);
        var previous = configurations.lock(datasetId).value().path("document");
        var next = compiled.path("document");
        if (!previous.path("process_rule").equals(next.path("process_rule")) || !previous.path("doc_form").equals(next.path("doc_form"))
                || !previous.path("doc_language").equals(next.path("doc_language"))
                // 保存库配置也会覆盖上传时的文件级规则，必须比较实际文件配置。
                || sync.forDataset(datasetId).stream().filter(j -> j.kind().equals("document") && !j.deleted()).anyMatch(j -> {
                    var actual = j.payload().path("configuration");
                    return !actual.path("process_rule").equals(next.path("process_rule"))
                            || !actual.path("doc_form").equals(next.path("doc_form"))
                            || !actual.path("doc_language").equals(next.path("doc_language"));
                })) contents.prepareReparse(datasetId);
        enqueueRebuild(datasetId, compiled, true);
    }

    @Override
    @Transactional
    public void rebuildDataset(UUID userId, String datasetId) {
        getWritableDataset(userId, datasetId);
        // 原件、配置和模型标识都在平台，重建受理不访问 Dify。
        enqueueRebuild(datasetId, configurations.get(datasetId).value(), false);
    }

    private void enqueueRebuild(String datasetId, com.fasterxml.jackson.databind.JsonNode configuration, boolean replaceProcessing) {
        var current = configurations.lock(datasetId);
        var jobs = sync.forDataset(datasetId);
        if (current.rebuilding() && jobs.stream().noneMatch(j -> j.status().equals("FAILED"))) {
            throw new BusinessException("knowledge_rebuilding", "已有重建任务，请等待完成");
        }
        for (var job : jobs) {
            if (job.kind().equals("document") && !job.deleted() && !archive.hasOriginal(datasetId, job.sourceId())) {
                throw new BusinessException("knowledge_original_missing", "有文档缺少平台原件，请重新上传后再重建");
            }
        }
        long generation = configurations.rebuild(current, configuration);
        for (var job : jobs) {
            if (job.deleted()) continue;
            var payload = (com.fasterxml.jackson.databind.node.ObjectNode) job.payload().deepCopy();
            payload.put("generation", generation);
            if (job.kind().equals("dataset")) payload.set("configuration", configuration.path("dataset"));
            else if (replaceProcessing) {
                var document = configuration.path("document").deepCopy();
                ((com.fasterxml.jackson.databind.node.ObjectNode) document).put("name", payload.path("filename").asText());
                payload.set("configuration", document);
            }
            sync.replaceForRebuild(job, payload);
        }
    }

    private com.fasterxml.jackson.databind.JsonNode compileSettings(String name, String description,
            com.agent.training.dify.dto.KnowledgeDatasetSettings settings) {
        if (settings == null) throw new BusinessException("bad_request", "请配置知识库索引和模型");
        String technique = optionalEnum(settings.getIndexingTechnique(), "high_quality", INDEXING_TECHNIQUES, "索引方式");
        settings.setIndexingTechnique(technique);
        if (settings.getProcessing() == null) settings.setProcessing(new StudentDocumentUploadOptions());
        settings.getProcessing().setIndexingTechnique(technique);
        var document = buildDocumentUploadRequest(null, settings.getProcessing());
        if ("economy".equals(technique) && !"text_model".equals(document.getDocForm())) {
            throw new BusinessException("bad_request", "经济索引仅支持普通文本分段");
        }
        var dataset = buildCreateDatasetRequest(name, description);
        dataset.setIndexingTechnique(technique);
        if ("high_quality".equals(technique)) {
            if (settings.getEmbeddingModelId() == null) throw new BusinessException("bad_request", "请选择 Embedding 模型");
            var model = models.resolve("text-embedding", settings.getEmbeddingModelId());
            dataset.setEmbeddingModel(model.model()); dataset.setEmbeddingModelProvider(model.provider());
            document.setEmbeddingModel(model.model()); document.setEmbeddingModelProvider(model.provider());
        } else settings.setEmbeddingModelId(null);
        var retrieval = buildDefaultRetrievalModel();
        String method = "economy".equals(technique) ? "keyword_search" : optionalEnum(settings.getSearchMethod(),
                "semantic_search", Set.of("semantic_search", "full_text_search", "hybrid_search"), "检索方式");
        settings.setSearchMethod(method);
        retrieval.setSearchMethod(method);
        retrieval.setTopK(optionalInt(settings.getTopK(), 4, 1, 20, "检索条数"));
        double threshold = settings.getScoreThreshold() == null ? 0.5 : settings.getScoreThreshold();
        if (!Double.isFinite(threshold) || threshold < 0 || threshold > 1) throw new BusinessException("bad_request", "分数阈值必须在 0 到 1 之间");
        retrieval.setScoreThresholdEnabled(Boolean.TRUE.equals(settings.getScoreThresholdEnabled()));
        retrieval.setScoreThreshold(threshold);
        boolean rerank = "high_quality".equals(technique) && Boolean.TRUE.equals(settings.getRerankingEnable());
        if ("hybrid_search".equals(method) && !rerank) throw new BusinessException("bad_request", "混合检索需要选择并启用重排模型");
        settings.setRerankingEnable(rerank); retrieval.setRerankingEnable(rerank);
        if (rerank) {
            if (settings.getRerankingModelId() == null) throw new BusinessException("bad_request", "请选择重排模型");
            var model = models.resolve("rerank", settings.getRerankingModelId());
            retrieval.getRerankingModel().setRerankingProviderName(model.provider());
            retrieval.getRerankingModel().setRerankingModelName(model.model());
            retrieval.setRerankingMode("reranking_model");
        } else settings.setRerankingModelId(null);
        dataset.setRetrievalModel(retrieval); document.setRetrievalModel(retrieval);
        var compiled = json.createObjectNode();
        compiled.set("settings", json.valueToTree(settings));
        compiled.set("dataset", json.valueToTree(dataset));
        compiled.set("document", json.valueToTree(document));
        return compiled;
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

}
