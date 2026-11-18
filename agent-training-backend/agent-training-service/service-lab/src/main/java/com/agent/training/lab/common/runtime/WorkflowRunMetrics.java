package com.agent.training.lab.common.runtime;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.UUID;

/** 从共享运行单读取积压快照。多个 Lab 实例看到的是同一份数据。 */
@Repository
@RequiredArgsConstructor
public class WorkflowRunMetrics {
    private final JdbcTemplate jdbc;

    public Snapshot snapshot() {
        // 单条查询共享 MVCC 快照。两组过滤条件分别匹配已有部分索引。
        return jdbc.queryForObject("""
                WITH active AS (
                    SELECT count(*) FILTER (WHERE status = 'QUEUED') AS queued,
                           count(*) FILTER (WHERE status = 'CLAIMED') AS claimed,
                           count(*) FILTER (WHERE status = 'RUNNING') AS running,
                           min(created_at) FILTER (WHERE status = 'QUEUED') AS first_waiting
                    FROM lab_workflow_run
                    WHERE status IN ('QUEUED', 'CLAIMED', 'RUNNING')
                ), audit AS (
                    SELECT count(*) AS pending, min(finished_at) AS first_pending
                    FROM lab_workflow_run WHERE audit_payload IS NOT NULL
                )
                SELECT queued, claimed, running, pending,
                       (EXTRACT(EPOCH FROM (statement_timestamp() - first_waiting)) * 1000)::bigint AS oldest_wait_ms,
                       (EXTRACT(EPOCH FROM (statement_timestamp() - first_pending)) * 1000)::bigint AS oldest_audit_ms
                FROM active CROSS JOIN audit
                """, (rs, row) -> new Snapshot("shared_database", rs.getLong("queued"), rs.getLong("claimed"),
                rs.getLong("running"), rs.getLong("pending"), rs.getObject("oldest_wait_ms", Long.class),
                rs.getObject("oldest_audit_ms", Long.class)));
    }

    public record Snapshot(String scope, long queued, long claimed, long running, long auditPending,
                           Long oldestWaitMs, Long oldestAuditMs) {}

    public TaskSnapshot snapshotForTask(UUID taskId) {
        // 领取后到开始调度前仍在排队。使用同一条 SQL、同一数据库时钟取得人数和等待时间。
        return jdbc.queryForObject("""
                SELECT count(DISTINCT user_id) FILTER (WHERE status = 'QUEUED') AS waiting,
                       count(DISTINCT user_id) FILTER (WHERE status = 'RUNNING') AS running,
                       (EXTRACT(EPOCH FROM (statement_timestamp()
                           - min(created_at) FILTER (WHERE status = 'QUEUED'))) * 1000)::bigint
                           AS oldest_wait_ms
                FROM lab_workflow_run
                WHERE task_id = ? AND status IN ('QUEUED', 'CLAIMED', 'RUNNING')
                """, (rs, row) -> new TaskSnapshot(rs.getLong("waiting"), rs.getLong("running"),
                rs.getObject("oldest_wait_ms", Long.class)), taskId);
    }

    public record TaskSnapshot(long waiting, long running, Long oldestWaitMs) {}
}
