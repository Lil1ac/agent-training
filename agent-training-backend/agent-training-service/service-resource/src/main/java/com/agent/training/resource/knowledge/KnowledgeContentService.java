package com.agent.training.resource.knowledge;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.model.PageResult;
import com.agent.training.resource.nativeflow.NativeDocuments;
import com.agent.training.resource.service.StudentKnowledgeDatasetService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.StringJoiner;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class KnowledgeContentService {
    private final KnowledgeContentStore contents;
    private final KnowledgeConfigurationStore configurations;
    private final KnowledgeSyncStore sync;
    private final StudentKnowledgeDatasetService datasets;
    public record View(String originalText, String text, long revision, String syncStatus, PageResult<JsonNode> segments) {}
    public record Edit(long revision, String content, Boolean enabled) {}

    public View read(UUID user, String datasetId, String documentId, int page, int size) {
        datasets.assertReadable(user, datasetId);
        var value = requireContent(datasetId, documentId);
        var segments = value.value().path("segments");
        var text = new StringJoiner("\n\n");
        segments.forEach(segment -> text.add(segment.path("content").asText()));
        return new View(value.value().path("originalText").asText(), text.toString(), value.revision(),
                sync.find("document", documentId).status(),
                KnowledgeContentStore.segmentPage(segments, Math.max(1, page), Math.max(1, Math.min(100, size))));
    }

    @Transactional
    public void edit(UUID user, String datasetId, String documentId, UUID segmentId, Edit edit) {
        configurations.lock(datasetId);
        // rebuildDataset 在同一事务检查写入归属，并提交整库同步任务；任何失败回滚本次编辑。
        datasets.assertReadable(user, datasetId);
        var saved = requireContent(datasetId, documentId);
        if (edit == null || edit.revision() != saved.revision()) throw new BusinessException("knowledge_content_conflict", "正文版本已变化，请刷新后重试");
        ObjectNode value = saved.value().deepCopy();
        ObjectNode segment = null;
        for (JsonNode item : value.path("segments")) if (segmentId.toString().equals(item.path("id").asText())) segment = (ObjectNode)item;
        if (segment == null) throw new BusinessException(404, "未找到平台分段");
        if (edit.content() == null && edit.enabled() == null) {
            throw new BusinessException("bad_request", "请提交分段正文或启用状态");
        }
        if (edit.content() != null) {
            if (edit.content().isBlank() || edit.content().length() > NativeDocuments.MAX_SEGMENT_LENGTH) {
                throw new BusinessException("bad_request", "分段文本不能为空，且不能超过 4000 字符");
            }
            segment.put("content", edit.content());
        }
        if (edit.enabled() != null) segment.put("enabled", edit.enabled());
        contents.update(datasetId, documentId, edit.revision(), value);
        datasets.rebuildDataset(user, datasetId);
    }

    private KnowledgeContentStore.Content requireContent(String datasetId, String documentId) {
        var job = sync.find("document", documentId);
        if (job == null || job.deleted() || !datasetId.equals(job.datasetId())) throw new BusinessException(404, "未找到平台文档");
        var value = contents.find(datasetId, documentId);
        if (value == null && "FAILED".equals(job.status())) {
            throw new BusinessException("knowledge_content_failed", "文档尚未解析成功，请查看上传记录中的失败原因");
        }
        if (value == null) throw new BusinessException("knowledge_content_pending", "正文正在解析保存，请稍后刷新，也可直接下载原件");
        return value;
    }
}
