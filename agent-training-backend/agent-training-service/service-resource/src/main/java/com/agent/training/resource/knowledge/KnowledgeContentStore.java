package com.agent.training.resource.knowledge;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.model.PageResult;
import java.util.ArrayList;
import java.util.List;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** 首次解析同时保存原文和分段。更新按修订号校验，禁止覆盖他人的编辑。 */
@Repository
@RequiredArgsConstructor
public class KnowledgeContentStore {
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    public record Content(JsonNode value, long revision, boolean edited) {}

    public Content find(String datasetId, String documentId) {
        return jdbc.query("SELECT content,revision,edited FROM knowledge_document_content WHERE dataset_id=? AND document_id=?",
                (rs, row) -> {
                    try { return new Content(json.readTree(rs.getString(1)), rs.getLong(2), rs.getBoolean(3)); }
                    catch (java.io.IOException error) { throw new java.sql.SQLException("Invalid platform content", error); }
                }, datasetId, documentId).stream().findFirst().orElse(null);
    }

    public void capture(String datasetId, String documentId, JsonNode value) {
        if (value == null || !value.path("segments").isArray() || !value.path("originalText").isTextual()) {
            throw new IllegalArgumentException("Invalid parsed content");
        }
        // 索引重试只允许补入首次解析的正文，不得覆盖文档编辑记录。
        jdbc.update("""
                INSERT INTO knowledge_document_content(dataset_id,document_id,content) VALUES (?,?,?::jsonb)
                ON CONFLICT(document_id) DO NOTHING
                """, datasetId, documentId, value.toString());
    }

    public void update(String datasetId, String documentId, long revision, JsonNode value) {
        if (jdbc.update("""
                UPDATE knowledge_document_content SET content=?::jsonb,revision=revision+1,edited=true,updated_at=now()
                WHERE dataset_id=? AND document_id=? AND revision=?
                """, value.toString(), datasetId, documentId, revision) != 1) {
            throw new BusinessException("knowledge_content_conflict", "正文已被其他操作修改，请刷新后再编辑");
        }
    }

    public PageResult<JsonNode> preview(String datasetId, String documentId, int page, int size) {
        var saved = find(datasetId, documentId);
        // 上传已受理而解析尚未提交时，预览没有可展示的分段。
        return saved == null ? new PageResult<>(List.of(), 0, page, size)
                : segmentPage(saved.value().path("segments"), page, size);
    }

    /** 编辑与只读预览共用分段结构。先按 long 计算偏移，再限制到实际数组长度。 */
    static PageResult<JsonNode> segmentPage(JsonNode segments, int page, int size) {
        int from = (int) Math.min(segments.size(), (long) (page - 1) * size);
        int to = Math.min(segments.size(), from + size);
        var items = new ArrayList<JsonNode>(to - from);
        for (int i = from; i < to; i++) items.add(segments.get(i));
        return new PageResult<>(items, segments.size(), page, size);
    }
}
