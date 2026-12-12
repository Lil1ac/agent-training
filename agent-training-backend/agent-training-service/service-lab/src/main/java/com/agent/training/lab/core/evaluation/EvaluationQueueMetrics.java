package com.agent.training.lab.core.evaluation;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 答卷数与实际占用的评测位来自同一个数据库快照。 */
@Component
class EvaluationQueueMetrics {
    private final JdbcTemplate jdbc;
    private volatile Snapshot snapshot = new Snapshot(0, 0, 0, 0, 0);

    EvaluationQueueMetrics(JdbcTemplate jdbc, MeterRegistry metrics) {
        this.jdbc = jdbc;
        Gauge.builder("lab.evaluation.pending", this, queue -> queue.snapshot.pending()).register(metrics);
        Gauge.builder("lab.evaluation.running", this, queue -> queue.snapshot.running()).register(metrics);
        Gauge.builder("lab.evaluation.active.slots", this, queue -> queue.snapshot.activeSlots()).register(metrics);
        Gauge.builder("lab.evaluation.errors", this, queue -> queue.snapshot.errors()).register(metrics);
        Gauge.builder("lab.evaluation.oldest.wait", this, queue -> queue.snapshot.waitSeconds())
                .baseUnit("seconds").register(metrics);
    }

    @Scheduled(fixedDelayString = "${workflow.meeting-notes-evaluation.metrics-ms:10000}")
    void refresh() {
        snapshot = jdbc.queryForObject("""
                SELECT count(*) FILTER (WHERE e.status='PENDING'), count(*) FILTER (WHERE e.status='RUNNING'),
                       count(*) FILTER (WHERE e.status='ERROR'),
                       COALESCE(extract(epoch FROM CURRENT_TIMESTAMP - min(s.submitted_at)
                           FILTER (WHERE e.status='PENDING')), 0),
                       count(*) FILTER (WHERE e.status='RUNNING' AND e.claim_token IS NOT NULL)
                           + (SELECT count(*) FROM lab_workflow_evaluation_case WHERE status='RUNNING')
                  FROM lab_workflow_evaluation e JOIN lab_workflow_submission s USING (submitted_run_id)
                 WHERE e.status IN ('PENDING','RUNNING','ERROR')
                """, (row, index) -> new Snapshot(row.getLong(1), row.getLong(2), row.getLong(3),
                row.getDouble(4), row.getLong(5)));
    }

    private record Snapshot(long pending, long running, long errors, double waitSeconds, long activeSlots) {}
}
