package com.agent.training.resource.knowledge;

import com.agent.training.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class KnowledgeGradingCorpus {
    private final JdbcTemplate jdbc;

    /** 教师主动绑定的共享资料才可用于出题。版本校验与取样必须读取同一个已就绪的快照。 */
    @org.springframework.transaction.annotation.Transactional(readOnly = true,
            isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public com.agent.training.resource.client.KnowledgeAccessClient.PracticeSource practiceSource(UUID id) {
        var revision = revision(id);
        var passages = jdbc.queryForList("""
                SELECT left(s.body, 800)
                FROM knowledge_native_segment s
                JOIN student_dataset_document d ON d.dataset_id=s.dataset_id AND d.document_id=s.document_id AND d.deleted=0
                JOIN knowledge_sync_job j ON j.dataset_id=s.dataset_id AND j.source_id=s.document_id
                    AND j.kind='document' AND NOT j.deleted AND j.status='READY' AND j.revision=s.sync_revision
                WHERE s.dataset_id=?
                ORDER BY row_number() OVER (PARTITION BY s.document_id ORDER BY s.segment_id), s.document_id
                LIMIT 6
                """, String.class, id.toString());
        if (passages.isEmpty()) throw new BusinessException(409, "当前共享知识库没有可用于出题的段落");
        return new com.agent.training.resource.client.KnowledgeAccessClient.PracticeSource(revision, passages);
    }

    public String revision(UUID id) {
        return revision(id, null, null);
    }

    /** 独立工作流只额外允许访问本人的资料。判题和对照实验仍调用无 actor 的共享语料入口。 */
    public String readableRevision(UUID id, UUID actor) {
        if (actor == null) throw new BusinessException(403, "资料访问身份无效");
        return revision(id, actor, null);
    }

    public String documentRevision(UUID id, UUID document, UUID actor) {
        if (actor == null || document == null) throw new BusinessException(403, "文档访问身份无效");
        return revision(id, actor, document);
    }

    private String revision(UUID id, UUID actor, UUID document) {
        // 同一快照内检查归属、资料集配置和索引。单篇提取只纳入选中的文档，
        // 检索与判题保持全库检查，不能使用缺失资料的索引。
        String revision = jdbc.queryForObject("""
                WITH corpus AS (
                    SELECT d.dataset_id, c.generation, c.configuration, parent.revision,
                           CAST(? AS varchar) AS target_document
                    FROM student_dataset d
                    JOIN knowledge_dataset_configuration c ON c.dataset_id=d.dataset_id
                    JOIN knowledge_sync_job parent ON parent.dataset_id=d.dataset_id
                        AND parent.kind='dataset' AND parent.source_id=d.dataset_id
                    WHERE d.dataset_id=? AND d.deleted=0
                        AND (d.visibility='TEACHER_SHARED' OR d.user_id=CAST(? AS uuid))
                        AND NOT c.rebuilding
                        AND NOT parent.deleted AND parent.status='READY'
                ), documents AS (
                    SELECT d.document_id, j.model_revision, j.revision AS sync_revision,
                        v.revision AS content_revision, v.content_digest, v.has_segments, j.status
                    FROM corpus c
                    JOIN student_dataset_document d ON d.dataset_id=c.dataset_id AND d.deleted=0
                        AND (c.target_document IS NULL OR d.document_id=c.target_document)
                    LEFT JOIN knowledge_sync_job j ON j.dataset_id=c.dataset_id AND j.source_id=d.document_id
                        AND j.kind='document' AND NOT j.deleted
                    LEFT JOIN knowledge_document_content v ON v.dataset_id=c.dataset_id AND v.document_id=d.document_id
                )
                SELECT (
                    SELECT encode(sha256(convert_to(jsonb_build_array(
                            c.dataset_id,c.generation,c.configuration,c.revision,
                            (SELECT jsonb_agg(jsonb_build_array(d.document_id,d.model_revision,d.sync_revision,
                                        d.content_revision,d.content_digest)
                                     ORDER BY d.document_id) FROM documents d))::text,'UTF8')),'hex')
                    FROM corpus c
                    WHERE EXISTS(SELECT 1 FROM documents)
                      AND NOT EXISTS(SELECT 1 FROM documents WHERE status IS DISTINCT FROM 'READY'
                          OR content_revision IS NULL
                          OR has_segments IS NOT TRUE)
                      AND NOT EXISTS(SELECT 1 FROM knowledge_sync_job j WHERE j.dataset_id=c.dataset_id
                          AND (c.target_document IS NULL OR j.kind='dataset' OR j.source_id=c.target_document)
                          AND (j.status NOT IN ('READY','DELETED') OR (j.kind='document' AND NOT j.deleted
                                AND NOT EXISTS(SELECT 1 FROM documents d WHERE d.document_id=j.source_id))))
                )
                """, String.class, document == null ? null : document.toString(), id.toString(), actor);
        if (revision == null) {
            if (document != null) throw new BusinessException(409, "请选择可读取且已完成索引的文档");
            throw new BusinessException(409, actor == null
                    ? "请选择教师共享知识库，并等待全部资料索引完成后再发布任务"
                    : "请选择本人或教师共享的知识库，等待全部资料完成当前平台的索引");
        }
        return revision;
    }
}
