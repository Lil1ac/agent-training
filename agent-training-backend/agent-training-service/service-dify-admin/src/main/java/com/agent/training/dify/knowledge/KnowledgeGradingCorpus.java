package com.agent.training.dify.knowledge;

import com.agent.training.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class KnowledgeGradingCorpus {
    private final JdbcTemplate jdbc;

    public String revision(UUID id) {
        // 一个数据库快照同时观察共享状态、配置代数、完整资料与其运行副本。
        // 变动期间拒绝分配版本，已发布规则只能用于同一套索引。
        String revision = jdbc.queryForObject("""
                WITH corpus AS (
                    SELECT d.dataset_id, c.generation, c.configuration, parent.runtime_id, parent.revision
                    FROM student_dataset d
                    JOIN knowledge_dataset_configuration c ON c.dataset_id=d.dataset_id
                    JOIN knowledge_sync_job parent ON parent.dataset_id=d.dataset_id
                        AND parent.kind='dataset' AND parent.source_id=d.dataset_id
                    WHERE d.dataset_id=? AND d.deleted=0 AND d.visibility='TEACHER_SHARED'
                        AND NOT c.rebuilding
                        AND NOT parent.deleted AND parent.status='READY' AND parent.runtime_id IS NOT NULL
                ), documents AS (
                    SELECT d.document_id, j.runtime_id, j.revision AS sync_revision,
                        v.revision AS content_revision, v.content AS content, j.status
                    FROM corpus c
                    JOIN student_dataset_document d ON d.dataset_id=c.dataset_id AND d.deleted=0
                    LEFT JOIN knowledge_sync_job j ON j.dataset_id=c.dataset_id AND j.source_id=d.document_id
                        AND j.kind='document' AND NOT j.deleted
                    LEFT JOIN knowledge_document_content v ON v.dataset_id=c.dataset_id AND v.document_id=d.document_id
                )
                SELECT (
                    SELECT encode(sha256(convert_to(jsonb_build_array(
                            c.dataset_id,c.generation,c.configuration,c.runtime_id,c.revision,
                            (SELECT jsonb_agg(jsonb_build_array(d.document_id,d.runtime_id,d.sync_revision,
                                        d.content_revision,encode(sha256(convert_to(d.content::text,'UTF8')),'hex'))
                                     ORDER BY d.document_id) FROM documents d))::text,'UTF8')),'hex')
                    FROM corpus c
                    WHERE EXISTS(SELECT 1 FROM documents)
                      AND NOT EXISTS(SELECT 1 FROM documents WHERE status IS DISTINCT FROM 'READY'
                          OR runtime_id IS NULL OR content_revision IS NULL
                          OR coalesce(content->>'stage','SEGMENTED') <> 'SEGMENTED'
                          OR jsonb_typeof(content->'segments') IS DISTINCT FROM 'array')
                      AND NOT EXISTS(SELECT 1 FROM knowledge_sync_job j WHERE j.dataset_id=c.dataset_id
                          AND (j.status NOT IN ('READY','DELETED') OR (j.kind='document' AND NOT j.deleted
                                AND NOT EXISTS(SELECT 1 FROM documents d WHERE d.document_id=j.source_id))))
                )
                """, String.class, id.toString());
        if (revision == null) {
            throw new BusinessException(409, "请选择教师共享知识库，并等待全部资料索引完成后再发布任务");
        }
        return revision;
    }
}
