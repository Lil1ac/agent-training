package com.agent.training.dify.knowledge;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.model.PageResult;
import com.agent.training.dify.service.StudentKnowledgeDatasetService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Service
@RequiredArgsConstructor
public class KnowledgeContentService {
    private final KnowledgeContentStore contents;
    private final KnowledgeConfigurationStore configurations;
    private final KnowledgeSyncStore sync;
    private final StudentKnowledgeDatasetService datasets;
    public record View(String originalText, String text, String docForm, long revision, String parseStage,
                       String syncStatus, PageResult<JsonNode> segments) {}
    public record Edit(long revision, String content, String answer, Boolean enabled, List<String> children) {}

    public View read(UUID user, String datasetId, String documentId, int page, int size) {
        datasets.assertReadable(user, datasetId);
        var value = requireContent(datasetId, documentId);
        var all = new ArrayList<JsonNode>(); value.value().path("segments").forEach(all::add);
        page = Math.max(1, page); size = Math.max(1, Math.min(100, size));
        int from = (int) Math.min(all.size(), (long)(page - 1) * size);
        String text = String.join("\n\n", all.stream().map(item -> item.path("content").asText()).toList());
        return new View(value.value().path("originalText").asText(), text, value.value().path("docForm").asText(), value.revision(),
                value.value().path("stage").asText("SEGMENTED"), sync.find("document", documentId).status(),
                new PageResult<>(all.subList(from, Math.min(all.size(), from + size)), (long)all.size(), page, size));
    }

    @Transactional
    public void edit(UUID user, String datasetId, String documentId, UUID segmentId, Edit edit) {
        configurations.lock(datasetId);
        // rebuildDataset 在同一事务检查写入归属，并提交整库同步任务；任何失败回滚本次编辑。
        datasets.assertReadable(user, datasetId);
        var saved = requireContent(datasetId, documentId);
        if ("EXTRACTED".equals(saved.value().path("stage").asText())) throw new BusinessException("knowledge_content_pending", "正文已保存，分段尚未完成，请等待或重试解析");
        if (edit == null || edit.revision() != saved.revision()) throw new BusinessException("knowledge_content_conflict", "正文版本已变化，请刷新后重试");
        ObjectNode value = saved.value().deepCopy();
        ObjectNode segment = null;
        for (JsonNode item : value.path("segments")) if (segmentId.toString().equals(item.path("id").asText())) segment = (ObjectNode)item;
        if (segment == null) throw new BusinessException(404, "未找到平台分段");
        if (edit.content() != null) {
            checkText(edit.content()); segment.put("content", edit.content());
            if ("hierarchical_model".equals(value.path("docForm").asText()) && edit.children() == null) {
                throw new BusinessException("bad_request", "父段修改时请同时提供子分段，避免检索内容与正文不一致");
            }
        }
        if (edit.answer() != null) { checkText(edit.answer()); segment.put("answer", edit.answer()); }
        if (edit.enabled() != null) segment.put("enabled", edit.enabled());
        if (edit.children() != null) {
            if (!"hierarchical_model".equals(value.path("docForm").asText()) || edit.children().isEmpty() || edit.children().size()>500) throw new BusinessException("bad_request", "子分段参数无效");
            var children = segment.putArray("children");
            for (String child : edit.children()) { checkText(child); children.addObject().put("id", UUID.randomUUID().toString()).put("content", child); }
        }
        contents.update(datasetId, documentId, edit.revision(), value);
        datasets.rebuildDataset(user, datasetId);
    }

    private KnowledgeContentStore.Content requireContent(String datasetId, String documentId) {
        var job = sync.find("document", documentId);
        if (job == null || job.deleted() || !datasetId.equals(job.datasetId())) throw new BusinessException(404, "未找到平台文档");
        var value = contents.find(datasetId, documentId);
        if (value == null) throw new BusinessException("knowledge_content_pending", "正文正在解析保存，稍后刷新即可；原件可直接下载");
        return value;
    }
    private void checkText(String text) {
        if (text == null || text.isBlank() || text.length()>100_000) throw new BusinessException("bad_request", "分段文本不能为空，且不能超过 100000 字符");
    }
}
