package com.agent.training.dify.knowledge;

import com.agent.training.common.exception.BusinessException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.*;

/** 持久化同步任务与副本映射。远端调用不持有平台数据库事务。 */
@Repository
@RequiredArgsConstructor
public class KnowledgeSyncStore {
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final KnowledgeContentStore contents;

    public JsonNode content(Job job) {
        var saved = contents.find(job.datasetId(), job.sourceId());
        // 只有正文尚未完成分段时，不能把空 segments 当作完整索引输入。
        return saved == null || "EXTRACTED".equals(saved.value().path("stage").asText()) ? null : saved.value();
    }

    public record Job(UUID id, String kind, String sourceId, String datasetId, JsonNode payload,
                      String runtimeId, long revision, boolean deleted, String status, String error, UUID leaseId) {}

    public void enqueue(String kind, String sourceId, String datasetId, JsonNode payload) {
        jdbc.update("""
                INSERT INTO knowledge_sync_job(id,kind,source_id,dataset_id,payload)
                VALUES (?,?,?,?,?::jsonb)
                """, UUID.randomUUID(), kind, sourceId, datasetId, payload.toString());
    }

    public Job find(String kind, String sourceId) {
        return jdbc.query("SELECT * FROM knowledge_sync_job WHERE kind=? AND source_id=?", this::map, kind, sourceId)
                .stream().findFirst().orElse(null);
    }

    public List<Job> forDataset(String datasetId) {
        return jdbc.query("SELECT * FROM knowledge_sync_job WHERE dataset_id=?", this::map, datasetId);
    }

    public String runtimeId(String kind, String sourceId) {
        Job job = find(kind, sourceId);
        if (job == null) throw new BusinessException(404, "未找到平台资料");
        if (job.deleted() || job.runtimeId() == null) throw new BusinessException("knowledge_not_ready", "资料已保存，检索副本尚未就绪");
        return job.runtimeId();
    }

    /** 上传在途可以继续检索已有文档；删除在途必须阻止旧内容参与新的检索。 */
    public void assertRunnable(Collection<String> datasetIds) {
        for (String datasetId : datasetIds) {
            Boolean ready = jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM knowledge_dataset_configuration WHERE dataset_id=? AND NOT rebuilding)", Boolean.class, datasetId);
            if (!Boolean.TRUE.equals(ready)) throw new BusinessException("knowledge_not_ready", "知识库正在重建或尚未配置，请完成后再运行");
            var jobs = forDataset(datasetId);
            for (Job job : jobs) {
                if ((job.kind().equals("dataset") && (job.deleted() || !job.status().equals("READY")))
                        || (job.deleted() && !job.status().equals("DELETED"))) {
                    throw new BusinessException("knowledge_not_ready", "知识库正在同步或清理，请完成后再运行");
                }
            }
            if (jobs.stream().anyMatch(j -> j.kind().equals("dataset"))
                    && jobs.stream().noneMatch(j -> j.kind().equals("document") && !j.deleted() && j.status().equals("READY"))) {
                throw new BusinessException("knowledge_not_ready", "资料已保存，请等待至少一份文档完成索引后再运行");
            }
        }
    }

    public void retry(String kind, String sourceId) {
        if (jdbc.update("""
                UPDATE knowledge_sync_job SET revision=revision+1,
                    status=CASE WHEN deleted THEN 'DELETING' ELSE 'PENDING' END,
                    error=NULL,retry_at=now(),updated_at=now()
                WHERE kind=? AND source_id=? AND status='FAILED'
                """, kind, sourceId) == 0) {
            throw new BusinessException("bad_request", "只有同步失败的资料需要重试");
        }
    }

    /** 墓碑不依赖远端 ID 已回写，响应丢失后仍能按平台编号清理副本。 */
    public void delete(String kind, String sourceId, String datasetId) {
        jdbc.update("""
                UPDATE knowledge_sync_job SET deleted=true,status='DELETING',revision=revision+1,
                    retry_at=now(),error=NULL,updated_at=now() WHERE kind=? AND source_id=? AND dataset_id=?
                """, kind, sourceId, datasetId);
    }

    /** 配置行锁串行化上传/重建/删除；旧租约保留到响应或到期，防止两代请求同时发送。 */
    public void replaceForRebuild(Job job, JsonNode payload) {
        jdbc.update("""
                UPDATE knowledge_sync_job SET payload=?::jsonb,revision=revision+1,status='PENDING',
                    runtime_id=NULL,error=NULL,retry_at=now(),updated_at=now() WHERE id=? AND NOT deleted
                """, payload.toString(), job.id());
        if (job.kind().equals("document")) {
            jdbc.update("UPDATE student_dataset_document SET indexing_status='waiting',updated_at=now() WHERE document_id=?", job.sourceId());
        }
    }

    @Transactional
    public Job claim() {
        List<Job> candidates = jdbc.query("""
                SELECT j.* FROM knowledge_sync_job j
                WHERE j.status NOT IN ('READY','DELETED') AND j.retry_at<=now()
                  AND (j.lease_until IS NULL OR j.lease_until<now())
                  AND NOT EXISTS(SELECT 1 FROM knowledge_sync_job busy WHERE busy.dataset_id=j.dataset_id
                      AND busy.lease_until>now())
                  AND (j.kind='dataset' OR NOT EXISTS(SELECT 1 FROM knowledge_sync_job parent
                      WHERE parent.kind='dataset' AND parent.source_id=j.dataset_id
                      AND parent.status NOT IN ('READY','DELETED')))
                ORDER BY CASE WHEN j.kind='dataset' THEN 0 ELSE 1 END,j.retry_at
                LIMIT 1 FOR UPDATE SKIP LOCKED
                """, this::map);
        if (candidates.isEmpty()) return null;
        Job job = candidates.get(0);
        UUID lease = UUID.randomUUID();
        String status = job.status().equals("PENDING") ? "SYNCING" : job.status();
        jdbc.update("UPDATE knowledge_sync_job SET lease_id=?,lease_until=now()+interval '5 minutes',status=? WHERE id=?", lease, status, job.id());
        return new Job(job.id(), job.kind(), job.sourceId(), job.datasetId(), job.payload(), job.runtimeId(),
                job.revision(), job.deleted(), status, job.error(), lease);
    }

    @Transactional
    public void finish(Job job, String runtimeId, String status, String error) {
        finishWithContent(job, runtimeId, status, error, null);
    }

    @Transactional
    public void finishWithContent(Job job, String runtimeId, String status, String error, JsonNode parsedContent) {
        // 与重建/删除保持同一锁顺序，避免“任务行 -> 配置行”的反向锁导致死锁。
        jdbc.queryForList("SELECT dataset_id FROM knowledge_dataset_configuration WHERE dataset_id=? FOR UPDATE", job.datasetId());
        int changed = jdbc.update("""
                UPDATE knowledge_sync_job SET runtime_id=coalesce(?,runtime_id),status=?,error=?,
                    retry_at=now()+(CASE WHEN ?='FAILED' THEN interval '60 seconds' ELSE interval '5 seconds' END),
                    lease_id=NULL,lease_until=NULL,updated_at=now()
                WHERE id=? AND revision=? AND lease_id=?
                """, runtimeId, status, error, status, job.id(), job.revision(), job.leaseId());
        // 删除或手动重试产生的新版本不能被旧结果覆盖，但允许释放旧领取者的租约。
        if (changed == 0) jdbc.update("UPDATE knowledge_sync_job SET lease_id=NULL,lease_until=NULL WHERE id=? AND lease_id=?", job.id(), job.leaseId());
        if (changed > 0 && job.kind().equals("document")) {
            if (parsedContent != null) contents.capture(job.datasetId(), job.sourceId(), parsedContent);
            jdbc.update("UPDATE student_dataset_document SET indexing_status=?,updated_at=now() WHERE document_id=?",
                    switch (status) { case "READY" -> "completed"; case "FAILED" -> "error"; case "INDEXING" -> "indexing"; default -> "waiting"; }, job.sourceId());
        }
        if (changed > 0) {
            // 全部本代文档完成后才解除重建门禁；追加上传仍可使用此前已就绪的文档。
            jdbc.update("""
                    UPDATE knowledge_dataset_configuration c SET rebuilding=false,updated_at=now()
                    WHERE c.dataset_id=? AND c.rebuilding AND NOT EXISTS (
                        SELECT 1 FROM knowledge_sync_job j WHERE j.dataset_id=c.dataset_id
                        AND j.status NOT IN ('READY','DELETED'))
                    """, job.datasetId());
        }
    }

    private Job map(ResultSet rs, int row) throws SQLException {
        try {
            return new Job(rs.getObject("id", UUID.class), rs.getString("kind"), rs.getString("source_id"),
                    rs.getString("dataset_id"), json.readTree(rs.getString("payload")), rs.getString("runtime_id"),
                    rs.getLong("revision"), rs.getBoolean("deleted"), rs.getString("status"), rs.getString("error"), rs.getObject("lease_id", UUID.class));
        } catch (java.io.IOException ex) { throw new SQLException("Invalid knowledge sync payload", ex); }
    }
}
