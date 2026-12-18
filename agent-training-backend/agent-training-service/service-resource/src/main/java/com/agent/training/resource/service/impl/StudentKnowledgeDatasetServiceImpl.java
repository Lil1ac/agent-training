package com.agent.training.resource.service.impl;

import com.agent.training.resource.dto.KnowledgeDatasetSettings;
import com.agent.training.common.exception.BusinessException;
import com.agent.training.resource.archive.KnowledgeDocumentArchive;
import com.agent.training.resource.nativeflow.NativeDocuments;
import com.agent.training.resource.dto.CreateStudentDatasetRequest;
import com.agent.training.resource.dto.StudentDatasetVO;
import com.agent.training.resource.entity.StudentDataset;
import com.agent.training.resource.entity.StudentDatasetDocument;
import com.agent.training.resource.mapper.StudentDatasetDocumentMapper;
import com.agent.training.resource.mapper.StudentDatasetMapper;
import com.agent.training.resource.service.StudentKnowledgeDatasetService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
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
    private static final Set<String> INDEXING_TECHNIQUES = Set.of("high_quality", "economy");

    private final StudentDatasetMapper datasetMapper;
    private final StudentDatasetDocumentMapper documentMapper;
    private final KnowledgeDocumentArchive archive;
    private final com.agent.training.resource.knowledge.KnowledgeSyncStore sync;
    private final com.fasterxml.jackson.databind.ObjectMapper json;
    private final com.agent.training.resource.knowledge.KnowledgeConfigurationStore configurations;
    private final com.agent.training.model.client.PlatformModelClient models;
    private final com.agent.training.resource.knowledge.KnowledgeContentStore contents;
    private final com.agent.training.resource.nativeflow.NativeDocumentReader documents;

    @Override
    public List<String> uploadFormats() {
        return documents.extensions();
    }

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
        if (name == null) throw new BusinessException("bad_request", "知识库名称不能为空");
        if (name.codePointCount(0, name.length()) > MAX_DATASET_NAME_LENGTH) {
            throw new BusinessException("bad_request", "知识库名称不能超过 40 个字符");
        }
        ensureStudentDatasetNameNotExists(userId, name);
        var configuration = compileSettings(request.getSettings());

        // 原件、归属与索引任务必须在同一个事务中保存。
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
                json.createObjectNode().put("generation", 1));
        row.setSyncStatus("PENDING");
        return row;
    }

    private void ensureStudentDatasetNameNotExists(UUID userId, String name) {
        StudentDataset existing = datasetMapper.selectOne(new LambdaQueryWrapper<StudentDataset>()
                .eq(StudentDataset::getUserId, userId)
                .eq(StudentDataset::getDatasetName, name)
                .last("LIMIT 1"));
        if (existing != null) {
            throw new BusinessException("dataset_name_duplicate", "你已经有同名知识库，请换一个名称");
        }
    }

    @Override
    @Transactional
    public StudentDatasetDocument uploadDocument(
            UUID userId,
            String datasetId,
            MultipartFile file) {
        StudentDataset dataset = getWritableDataset(userId, datasetId);
        var configuration = configurations.get(datasetId);
        if (configuration.rebuilding()) throw new BusinessException("knowledge_rebuilding", "请等待重建完成后再上传新文件");
        validateUploadFile(file);

        try {
            byte[] contents = file.getBytes();

            StudentDatasetDocument row = new StudentDatasetDocument();
            row.setId(UUID.randomUUID());
            row.setUserId(userId);
            row.setDatasetId(dataset.getDatasetId());
            row.setDocumentId(row.getId().toString());
            // 原生文本在入队前验证，已确认的分段与原件在同一事务提交。向量化只在事务外执行。
            try {
                // 二进制原件只检查文件头，实际解析在索引工作线程进行，上传事务不等待容器。
                if (!documents.validate(file.getOriginalFilename(), contents)) {
                    this.contents.capture(datasetId, row.getDocumentId(),
                            NativeDocuments.parse(row.getDocumentId(), file.getOriginalFilename(), contents));
                }
            } catch (IllegalArgumentException invalid) {
                throw new BusinessException("bad_request", invalid.getMessage());
            }
            row.setFileName(file.getOriginalFilename());
            documentMapper.insert(row);
            archive.saveOriginal(row.getDatasetId(), row.getDocumentId(),
                    row.getFileName(), file.getContentType(), contents);
            var payload = json.createObjectNode();
            payload.put("filename", row.getFileName());
            payload.put("mime_type", file.getContentType() == null ? "application/octet-stream" : file.getContentType());
            payload.put("generation", configuration.generation());
            payload.set("configuration", configuration.value());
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

    @Override
    public List<StudentDatasetDocument> listUploadRecords(UUID userId, String datasetId) {
        assertReadable(userId, datasetId);
        var documents = documentMapper.selectList(new LambdaQueryWrapper<StudentDatasetDocument>()
                .eq(StudentDatasetDocument::getDatasetId, datasetId)
                .orderByDesc(StudentDatasetDocument::getCreatedAt)
                .orderByAsc(StudentDatasetDocument::getDocumentId));
        sync.attachDocumentStatus(datasetId, documents);
        return documents;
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
        if (!uploadFormats().contains(ext) || !filename.equals(file.getOriginalFilename())) {
            throw new BusinessException("bad_request", "当前支持 " + String.join("、", uploadFormats()) + " 文件，请检查文件名");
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
        vo.setSyncStatus(job == null ? "FAILED" : job.status());
        vo.setSyncError(job == null ? "缺少索引任务" : job.error());
        var configuration = configurations.get(row.getDatasetId());
        var documents = sync.forDataset(row.getDatasetId()).stream().filter(j -> j.kind().equals("document") && !j.deleted()).toList();
        vo.setIndexingTechnique(configuration.value().path("indexingTechnique").asText());
        vo.setGeneration(configuration.generation());
        vo.setRebuilding(configuration.rebuilding());
        vo.setTotalDocuments(documents.size());
        vo.setReadyDocuments((int) documents.stream().filter(j -> j.status().equals("READY")).count());
        // 资料集已创建不代表文档已可检索，尤其是首次解析/索引失败时。
        if (job != null && job.status().equals("READY") && vo.getReadyDocuments() == 0) {
            boolean failed = documents.stream().anyMatch(j -> j.status().equals("FAILED"));
            vo.setSyncStatus(documents.isEmpty() ? "EMPTY" : failed ? "FAILED" : "INDEXING");
            vo.setSyncError(failed ? "文档解析或索引失败，已保存的内容仍可查看，请重试索引" : null);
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
    public com.agent.training.resource.dto.KnowledgeSettingsView getSettings(UUID userId, String datasetId) {
        assertReadable(userId, datasetId);
        var current = configurations.get(datasetId);
        var docs = sync.forDataset(datasetId).stream().filter(j -> j.kind().equals("document") && !j.deleted()).toList();
        return new com.agent.training.resource.dto.KnowledgeSettingsView(
                json.convertValue(current.value(), KnowledgeDatasetSettings.class),
                current.generation(), current.rebuilding(), docs.size(),
                (int) docs.stream().filter(j -> j.status().equals("READY")).count(),
                (int) docs.stream().filter(j -> j.status().equals("FAILED")).count());
    }

    @Override
    @Transactional
    public void saveSettings(UUID userId, String datasetId, KnowledgeDatasetSettings settings) {
        getWritableDataset(userId, datasetId);
        enqueueRebuild(datasetId, compileSettings(settings));
    }

    @Override
    @Transactional
    public void rebuildDataset(UUID userId, String datasetId) {
        getWritableDataset(userId, datasetId);
        // 重建只提交任务，后台按配置读取原件并构建新索引。
        enqueueRebuild(datasetId, configurations.get(datasetId).value());
    }

    private void enqueueRebuild(String datasetId, com.fasterxml.jackson.databind.JsonNode configuration) {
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
            // 重建只改变索引，已确认的正文和人工编辑的分段继续作为输入。
            if ("document".equals(job.kind())) payload.set("configuration", configuration);
            sync.replaceForRebuild(job, payload);
        }
    }

    private com.fasterxml.jackson.databind.JsonNode compileSettings(KnowledgeDatasetSettings settings) {
        if (settings == null || settings.getIndexingTechnique() == null
                || !INDEXING_TECHNIQUES.contains(settings.getIndexingTechnique())) {
            throw new BusinessException("bad_request", "请选择全文或向量索引");
        }
        if ("high_quality".equals(settings.getIndexingTechnique())) {
            if (settings.getEmbeddingModelId() == null) throw new BusinessException("bad_request", "请选择向量模型");
            models.resolve("text-embedding", settings.getEmbeddingModelId());
        } else {
            settings.setEmbeddingModelId(null);
        }
        return json.valueToTree(settings);
    }
    private static String trimToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

}
