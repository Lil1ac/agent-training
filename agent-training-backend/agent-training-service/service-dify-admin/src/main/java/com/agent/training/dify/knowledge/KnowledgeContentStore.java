package com.agent.training.dify.knowledge;

import com.agent.training.common.exception.BusinessException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** 正文先回存，完整分段再补齐；已完成或人工编辑的版本不被解析回执覆盖。 */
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
        String stage = value.path("stage").asText("SEGMENTED");
        if (!java.util.Set.of("EXTRACTED", "SEGMENTED").contains(stage)
                || (stage.equals("EXTRACTED") && !value.path("segments").isEmpty())) throw new IllegalArgumentException("Invalid parse stage");
        jdbc.update("""
                INSERT INTO knowledge_document_content(dataset_id,document_id,content) VALUES (?,?,?::jsonb)
                ON CONFLICT(document_id) DO UPDATE SET content=EXCLUDED.content,
                    revision=knowledge_document_content.revision+1,updated_at=now()
                WHERE NOT knowledge_document_content.edited
                  AND knowledge_document_content.dataset_id=EXCLUDED.dataset_id
                  AND knowledge_document_content.content->>'stage'='EXTRACTED'
                  AND coalesce(EXCLUDED.content->>'stage','SEGMENTED')='SEGMENTED'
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

    public void prepareReparse(String datasetId) {
        Boolean edited = jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM knowledge_document_content c JOIN knowledge_sync_job j ON j.kind='document' AND j.source_id=c.document_id WHERE c.dataset_id=? AND c.edited AND NOT j.deleted)", Boolean.class, datasetId);
        if (Boolean.TRUE.equals(edited)) throw new BusinessException("knowledge_content_edited", "已有人工编辑的分段。修改分段规则会覆盖编辑，请新建知识库重新上传；模型与检索参数仍可修改");
        jdbc.update("DELETE FROM knowledge_document_content WHERE dataset_id=?", datasetId);
    }

    public com.dify.infra.app.knowledge.segment.dto.SegmentListResponse preview(String datasetId, String documentId, int page, int size) {
        var saved = find(datasetId, documentId);
        var all = saved == null ? json.createArrayNode() : saved.value().path("segments");
        var response = json.createObjectNode().put("page", page).put("limit", size).put("total", all.size())
                .put("has_more", (long)page * size < all.size());
        var items = response.putArray("data");
        for (int i = (int)Math.min(all.size(), (long)(page - 1) * size); i < Math.min(all.size(), (long)page * size); i++) {
            var item = (com.fasterxml.jackson.databind.node.ObjectNode) all.get(i).deepCopy();
            item.put("document_id", documentId).put("word_count", item.path("content").asText().length()); items.add(item);
        }
        return json.convertValue(response, com.dify.infra.app.knowledge.segment.dto.SegmentListResponse.class);
    }
}
