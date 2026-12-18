package com.agent.training.resource.nativeflow;

import com.agent.training.resource.archive.ObjectTransfer;
import com.agent.training.runner.RunnerClient;
import com.agent.training.workflow.client.NodeRuntimeClient.Upload;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;
import java.util.concurrent.Semaphore;

/** 运行附件只产生一次受限正文快照，不参与知识库索引或共享。 */
@Service
public class WorkflowAttachments {
    private final JdbcTemplate jdbc;
    private final NativeDocumentReader reader;
    private final TransactionTemplate tx;
    private final Semaphore slots = new Semaphore(2);

    public WorkflowAttachments(JdbcTemplate jdbc, NativeDocumentReader reader, PlatformTransactionManager manager) {
        this.jdbc = jdbc;
        this.reader = reader;
        this.tx = new TransactionTemplate(manager);
    }

    public UUID upload(Upload file) {
        if (file == null || file.actor() == null || file.task() == null || file.bytes() == null
                || file.bytes().length == 0 || file.bytes().length > 10 * 1024 * 1024
                || file.fileName() == null || file.fileName().isBlank() || file.fileName().length() > 255
                || file.fileName().contains("/") || file.fileName().contains("\\")
                || file.fileName().indexOf('.') < 1 || file.fileName().chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("附件无效");
        }
        if (!slots.tryAcquire()) throw new DirectModelClient.Busy();
        try {
            UUID id = UUID.randomUUID();
            checkLimit(file);
            String body = reader.parse(id.toString(), file.fileName(), file.bytes()).path("originalText").asText("");
            if (body.isBlank() || body.length() > 12000) throw new IllegalArgumentException("附件正文须为 1 到 12000 字符");
            String digest = ObjectTransfer.digest(file.bytes());
            tx.executeWithoutResult(status -> {
                // 解析已在事务外完成。按用户串行复核，避免并发上传超额。
                jdbc.queryForList("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", "input:" + file.actor());
                checkLimit(file);
                jdbc.update("""
                        INSERT INTO workflow_attachment
                            (id,actor_id,task_id,file_name,content_size,sha256,original_content,extracted_text)
                        VALUES (?,?,?,?,?,?,?,?)
                        """, id, file.actor(), file.task(), file.fileName(), file.bytes().length,
                        digest, file.bytes(), body);
            });
            return id;
        } catch (RunnerClient.Failure failure) {
            if (failure.problem() == RunnerClient.Problem.CAPACITY) throw new DirectModelClient.Busy();
            throw new IllegalArgumentException("附件解析失败");
        } finally {
            slots.release();
        }
    }

    private void checkLimit(Upload file) {
        Boolean allowed = jdbc.queryForObject("""
                SELECT count(*)<20 AND coalesce(sum(content_size),0)+?<=52428800
                FROM workflow_attachment WHERE actor_id=? AND expires_at>now()
                """, Boolean.class, file.bytes().length, file.actor());
        if (!Boolean.TRUE.equals(allowed)) throw new IllegalArgumentException("附件配额不足");
    }

    public String resolve(UUID actor, UUID task, UUID id) {
        if (actor == null || task == null || id == null) throw new IllegalArgumentException("附件无效");
        return jdbc.query("""
                SELECT extracted_text FROM workflow_attachment
                WHERE actor_id=? AND task_id=? AND id=? AND expires_at>now()
                """, (rs, i) -> rs.getString(1), actor, task, id).stream().findFirst()
                .orElseThrow(() -> new IllegalArgumentException("附件不可用，请重新上传"));
    }
}
