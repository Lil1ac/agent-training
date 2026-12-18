package com.agent.training.resource.knowledge;

import com.agent.training.resource.entity.StudentDatasetDocument;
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

/** 记录解析、索引和清理任务。模型调用在数据库事务外执行。 */
@Repository
@RequiredArgsConstructor
public class KnowledgeSyncStore {
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final KnowledgeContentStore contents;

    public JsonNode content(Job job) {
        var saved = contents.find(job.datasetId(), job.sourceId());
        return saved == null ? null : saved.value();
    }

    public record Job(UUID id, String kind, String sourceId, String datasetId, JsonNode payload,
                      long revision, boolean deleted, String status, String error, UUID leaseId) {}

    /** 仅索引任务保存处理状态。列表按库一次读取，避免逐份加载包含模型配置的任务载荷。 */
    public void attachDocumentStatus(String datasetId, List<StudentDatasetDocument> documents) {
        if (documents.isEmpty()) return;
        record State(String id, String status, String error) {}
        var states = new HashMap<String, State>();
        jdbc.query("""
                SELECT source_id, status, error FROM knowledge_sync_job
                WHERE dataset_id=? AND kind='document' AND NOT deleted
                """, (rs, row) -> new State(rs.getString(1), rs.getString(2), rs.getString(3)), datasetId)
                .forEach(state -> states.put(state.id(), state));
        for (var document : documents) {
            var state = states.get(document.getDocumentId());
            document.setSyncStatus(state == null ? "FAILED" : state.status());
            document.setSyncError(state == null ? "缺少文档索引任务" : state.error());
        }
    }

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

    /** 先标记删除并递增版本，阻止在途索引恢复已删除的内容。 */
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
                    model_revision=NULL,error=NULL,retry_at=now(),updated_at=now() WHERE id=? AND NOT deleted
                """, payload.toString(), job.id());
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
        return new Job(job.id(), job.kind(), job.sourceId(), job.datasetId(), job.payload(),
                job.revision(), job.deleted(), status, job.error(), lease);
    }

    @Transactional
    public void fail(Job job, String error) {
        finishClaim(job, null, "FAILED", error, null, false);
    }

    @Transactional
    public boolean finishIndex(Job job, Long modelRevision, JsonNode parsedContent) {
        return finishClaim(job, modelRevision, job.deleted() ? "DELETED" : "READY", null, parsedContent, false);
    }

    /** 确定性失败不重复消耗解析资源，手动重试、重建和删除仍可重设 retry_at。 */
    @Transactional
    public void rejectDocument(Job job, String error) {
        if (!"document".equals(job.kind()) || job.deleted()) throw new IllegalArgumentException("无效的解析任务");
        finishClaim(job, null, "FAILED", error, null, true);
    }

    private boolean finishClaim(Job job, Long modelRevision, String status, String error, JsonNode parsedContent,
                                boolean waitForUser) {
        // 与重建/删除保持同一锁顺序，避免“任务行 -> 配置行”的反向锁导致死锁。
        jdbc.queryForList("SELECT dataset_id FROM knowledge_dataset_configuration WHERE dataset_id=? FOR UPDATE", job.datasetId());
        int changed = jdbc.update("""
                UPDATE knowledge_sync_job SET model_revision=?,status=?,error=?,
                    retry_at=CASE WHEN ? THEN 'infinity'::timestamptz WHEN ?='FAILED' THEN now()+interval '60 seconds'
                        ELSE now()+interval '5 seconds' END,
                    lease_id=NULL,lease_until=NULL,updated_at=now()
                WHERE id=? AND revision=? AND lease_id=? AND lease_until>now()
                """, modelRevision, status, error, waitForUser, status, job.id(), job.revision(), job.leaseId());
        // 删除或手动重试产生的新版本不能被旧结果覆盖，但允许释放旧领取者的租约。
        if (changed == 0) jdbc.update("UPDATE knowledge_sync_job SET lease_id=NULL,lease_until=NULL WHERE id=? AND lease_id=?", job.id(), job.leaseId());
        if (changed > 0 && job.kind().equals("document") && parsedContent != null) {
            contents.capture(job.datasetId(), job.sourceId(), parsedContent);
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
        return changed > 0;
    }

    private Job map(ResultSet rs, int row) throws SQLException {
        try {
            return new Job(rs.getObject("id", UUID.class), rs.getString("kind"), rs.getString("source_id"),
                    rs.getString("dataset_id"), json.readTree(rs.getString("payload")),
                    rs.getLong("revision"), rs.getBoolean("deleted"), rs.getString("status"), rs.getString("error"), rs.getObject("lease_id", UUID.class));
        } catch (java.io.IOException ex) { throw new SQLException("Invalid knowledge sync payload", ex); }
    }
}
