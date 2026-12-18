package com.agent.training.resource.archive;

import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/** 领取和确认分别自动提交，网络 I/O 不持有事务。租约到期后同键重试可安全覆盖未确认的副本。 */
@Slf4j
@Component
class ObjectMover {
    private final JdbcTemplate jdbc;
    private final ObjectBucket bucket;
    private final ObjectTransfer transfer;
    private final boolean restore;
    private final AtomicBoolean running = new AtomicBoolean();
    private final java.util.concurrent.ExecutorService worker = Executors.newSingleThreadExecutor(task -> {
        var thread = new Thread(task, "resource-object-mover");
        thread.setDaemon(true);
        return thread;
    });

    ObjectMover(JdbcTemplate jdbc, ObjectBucket bucket, ObjectTransfer transfer,
                @Value("${workflow.storage.restore:false}") boolean restore) {
        this.jdbc = jdbc;
        this.bucket = bucket;
        this.transfer = transfer;
        this.restore = restore;
        if (restore && !bucket.enabled()) throw new IllegalArgumentException("回填原件需要先配置原桶");
    }

    private enum Source {
        KNOWLEDGE("knowledge_document_archive", "knowledge", "archive_status='stored' AND deleted_at IS NULL"),
        ATTACHMENT("workflow_attachment", "input", "expires_at>now()");

        final String table;
        final String prefix;
        final String live;

        Source(String table, String prefix, String live) {
            this.table = table;
            this.prefix = prefix;
            this.live = live;
        }
    }

    private record Row(UUID id, String sum, long size, byte[] bytes, String key, OffsetDateTime lease) {}

    @Scheduled(fixedDelayString = "${workflow.storage.interval-ms:3000}", initialDelay = 1500)
    void schedule() {
        if (!running.compareAndSet(false, true)) return;
        worker.execute(() -> {
            try { drain(); }
            catch (RuntimeException failure) { log.warn("原件调度失败 cause={}", failure.getClass().getSimpleName()); }
            finally { running.set(false); }
        });
    }

    @PreDestroy
    void close() { worker.shutdownNow(); }

    void drain() {
        expire();
        if (!bucket.enabled()) return;
        for (var source : Source.values()) {
            for (int i = 0; i < 4 && !Thread.currentThread().isInterrupted(); i++) {
                Row row = claim(source);
                if (row == null) break;
                try {
                    move(source, row);
                } catch (RuntimeException failure) {
                    log.warn("迁移原件失败，将在租约到期后重试 scope={}, id={}, cause={}",
                            source.prefix, row.id(), failure.getClass().getSimpleName());
                    break;
                }
            }
        }
    }

    private Row claim(Source source) {
        // 表名和谓词只取内部枚举。恢复时也处理已软删除的归档，确保完整回退。
        String pending = restore ? "object_key IS NOT NULL AND original_content IS NULL"
                : source.live + " AND original_content IS NOT NULL AND sha256 IS NOT NULL";
        String sql = """
                WITH candidate AS (
                    SELECT id FROM %1$s WHERE %2$s AND (move_after IS NULL OR move_after<=now())
                    ORDER BY move_after NULLS FIRST,id FOR UPDATE SKIP LOCKED LIMIT 1
                )
                UPDATE %1$s t SET move_after=now()+interval '2 minutes'
                FROM candidate c WHERE c.id=t.id
                RETURNING t.id,t.sha256,t.content_size,t.original_content,t.object_key,t.move_after
                """.formatted(source.table, pending);
        return jdbc.query(sql, (rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getString(2),
                rs.getLong(3), rs.getBytes(4), rs.getString(5), rs.getObject(6, OffsetDateTime.class)))
                .stream().findFirst().orElse(null);
    }

    private void move(Source source, Row row) {
        String where = " WHERE id=? AND sha256=? AND move_after=? AND move_after>now()";
        if (restore) {
            if (!ObjectTransfer.key(source.prefix, row.id(), row.sum()).equals(row.key())) {
                throw new IllegalStateException("原件键不匹配");
            }
            byte[] bytes = transfer.load(row.key(), row.size(), row.sum());
            jdbc.update("UPDATE " + source.table + " SET original_content=?,move_after=NULL" + where
                    + " AND original_content IS NULL AND object_key=?", bytes, row.id(), row.sum(), row.lease(), row.key());
        } else {
            if (row.size() != row.bytes().length) throw new IllegalStateException("原件大小不匹配");
            String key = transfer.copy(source.prefix, row.id(), row.sum(), row.bytes());
            jdbc.update("UPDATE " + source.table + " SET object_key=?,original_content=NULL,move_after=NULL" + where
                    + " AND original_content IS NOT NULL", key, row.id(), row.sum(), row.lease());
        }
    }

    private void expire() {
        // 删除原行和登记远端清理同一条 SQL 提交。曾领取但未确认的上传也可能在桶中留下对象，
        // 必须等上传租约到期再清理，避免慢上传在删除完成后重新写回。
        jdbc.update("""
                WITH expired AS (
                    DELETE FROM workflow_attachment WHERE id IN (
                        SELECT id FROM workflow_attachment WHERE expires_at<=now()
                        ORDER BY expires_at FOR UPDATE SKIP LOCKED LIMIT 64)
                    RETURNING id,sha256,object_key,move_after
                )
                INSERT INTO workflow_attachment_cleanup(id,sha256,retry_at)
                SELECT id,sha256,greatest(now(),move_after) FROM expired
                WHERE object_key IS NOT NULL OR move_after IS NOT NULL
                """);
        if (!bucket.enabled()) return;
        record Removal(UUID id, String sum, OffsetDateTime lease) {}
        for (int i = 0; i < 8 && !Thread.currentThread().isInterrupted(); i++) {
            var pending = jdbc.query("""
                    UPDATE workflow_attachment_cleanup SET retry_at=now()+interval '2 minutes'
                    WHERE id=(SELECT id FROM workflow_attachment_cleanup WHERE retry_at<=now()
                        ORDER BY retry_at,id FOR UPDATE SKIP LOCKED LIMIT 1)
                    RETURNING id,sha256,retry_at
                    """, (rs, n) -> new Removal(rs.getObject(1, UUID.class), rs.getString(2),
                    rs.getObject(3, OffsetDateTime.class)));
            if (pending.isEmpty()) break;
            var row = pending.get(0);
            try {
                bucket.remove(ObjectTransfer.key("input", row.id(), row.sum()));
                jdbc.update("DELETE FROM workflow_attachment_cleanup WHERE id=? AND retry_at=?",
                        row.id(), row.lease());
            } catch (RuntimeException failed) {
                log.warn("临时附件清理将重试 id={}", row.id());
                break;
            }
        }
    }
}
