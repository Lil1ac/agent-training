package com.agent.training.lab.core.evaluation;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

import static com.agent.training.lab.core.evaluation.MeetingNotesEvaluation.*;

@Repository
public class MeetingNotesEvaluationStore {
    private static final int MAX_CAPACITY_RETRIES = 12;
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    private final ParallelEvaluationCases parallel;

    public MeetingNotesEvaluationStore(JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
        this.parallel = new ParallelEvaluationCases(jdbc);
    }

    public void enqueue(UUID submission) {
        enqueue(submission, Kind.MEETING_NOTES);
    }

    public void enqueue(UUID submission, Kind kind) {
        jdbc.update("""
                INSERT INTO lab_workflow_evaluation (submitted_run_id, evaluation_type) VALUES (?, ?)
                ON CONFLICT (submitted_run_id) DO NOTHING
                """, submission, kind.name());
    }

    public State find(UUID submission) {
        return jdbc.query("""
                SELECT status, case_results, total_cases, reason, review_reason, reviewer_id, evaluation_type, student_feedback
                  FROM lab_workflow_evaluation WHERE submitted_run_id = ?
                """, (row, index) -> {
            String cases = row.getString("case_results");
            return new State(Status.valueOf(row.getString("status")), parseCases(cases),
                    row.getObject("total_cases", Integer.class), row.getString("reason"), row.getString("review_reason"),
                    row.getObject("reviewer_id", UUID.class), Kind.valueOf(row.getString("evaluation_type")), cases,
                    row.getString("student_feedback"));
        }, submission).stream().findFirst().orElse(null);
    }

    public boolean retryCase(UUID submission, Kind kind, int index, String expectedCases) {
        return jdbc.update("""
                UPDATE lab_workflow_evaluation
                   SET status='PENDING', retry_case_index=?, capacity_retries=0, available_at=CURRENT_TIMESTAMP
                 WHERE submitted_run_id=? AND evaluation_type=? AND status='ERROR'
                   AND retry_case_index IS NULL AND ? >= 0 AND ? < total_cases
                   AND jsonb_array_length(case_results)=total_cases AND case_results=CAST(? AS jsonb)
                """, index, submission, kind.name(), index, index, expectedCases) == 1;
    }

    @Transactional
    public Claim claim() {
        // 只在领取事务中串行化容量检查。等待引擎时不持有数据库锁。
        if (!Boolean.TRUE.equals(jdbc.queryForObject("SELECT pg_try_advisory_xact_lock(584243001)", Boolean.class))) {
            return null;
        }
        // 只有本次领取的准备令牌仍在，才能证明 Worker 尚未获准调用引擎。
        jdbc.update("""
                UPDATE lab_workflow_evaluation SET status='PENDING', claim_token=NULL, claim_until=NULL,
                    prepared_token=NULL, available_at=CURRENT_TIMESTAMP
                WHERE status='RUNNING' AND claim_until <= CURRENT_TIMESTAMP AND prepared_token=claim_token
                """);
        jdbc.update("""
                UPDATE lab_workflow_evaluation SET status='ERROR', claim_token=NULL, claim_until=NULL,
                    retry_case_index=NULL, reason='判题运行终态未能确认'
                WHERE status='RUNNING' AND claim_until <= CURRENT_TIMESTAMP
                """);
        parallel.recoverExpired();
        boolean capacity = Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT (SELECT count(*) FROM lab_workflow_evaluation WHERE status='RUNNING' AND claim_token IS NOT NULL)
                     + (SELECT count(*) FROM lab_workflow_evaluation_case WHERE status='RUNNING') < max_active
                  FROM lab_evaluation_budget WHERE id=1
                """, Boolean.class));
        if (!capacity) return null;

        // 先让在途用例少的答卷获得机会。同占位时让出给最久未派发的答卷。
        var selection = jdbc.query("""
                SELECT submitted_run_id, evaluation_type, retry_case_index, jsonb_array_length(case_results), capacity_retries
                  FROM lab_workflow_evaluation e
                 WHERE status IN ('PENDING','RUNNING') AND claim_token IS NULL AND available_at<=statement_timestamp()
                   AND (NOT EXISTS (SELECT 1 FROM lab_workflow_evaluation_case c WHERE c.submitted_run_id=e.submitted_run_id)
                     OR (EXISTS (SELECT 1 FROM lab_workflow_evaluation_case c WHERE c.submitted_run_id=e.submitted_run_id
                                          AND c.status='PENDING' AND c.available_at<=statement_timestamp())
                         AND NOT EXISTS (SELECT 1 FROM lab_workflow_evaluation_case c WHERE c.submitted_run_id=e.submitted_run_id
                                          AND c.status='ERROR')))
                 ORDER BY (SELECT count(*) FROM lab_workflow_evaluation_case c
                            WHERE c.submitted_run_id=e.submitted_run_id AND c.status='RUNNING'),
                          available_at, submitted_run_id
                 LIMIT 1 FOR UPDATE OF e SKIP LOCKED
                """, (row, i) -> new Candidate(row.getObject(1, UUID.class), Kind.valueOf(row.getString(2)),
                row.getObject(3, Integer.class), row.getInt(4), row.getInt(5))).stream().findFirst().orElse(null);
        if (selection == null) return null;
        UUID token = UUID.randomUUID();
        if (selection.retryIndex() == null && selection.kind() != Kind.MEETING_NOTES) {
            return parallel.claim(selection, token);
        }
        jdbc.update("""
                UPDATE lab_workflow_evaluation SET status='RUNNING', claim_token=?, prepared_token=?,
                    claim_until=CURRENT_TIMESTAMP + INTERVAL '3 minutes' WHERE submitted_run_id=?
                """, token, token, selection.id());
        boolean retry = selection.retryIndex() != null;
        return new Claim(selection.id(), token, retry ? selection.retryIndex() : selection.completed(),
                selection.retries(), selection.kind(), retry, false);
    }

    /** 先持久化执行边界。此后进程退出，即使尚未收到终态也不能自动重放。 */
    @Transactional
    public boolean startCase(Claim claim) {
        return startCase(claim, 0);
    }

    @Transactional
    public boolean startCase(Claim claim, int total) {
        if (claim.parallelCase()) return parallel.start(claim, total);
        return jdbc.update("""
                UPDATE lab_workflow_evaluation SET prepared_token=NULL,
                    first_started_at=COALESCE(first_started_at,clock_timestamp()),
                    claim_until=CURRENT_TIMESTAMP + INTERVAL '3 minutes'
                 WHERE submitted_run_id=? AND status='RUNNING' AND claim_token=? AND prepared_token=?
                   AND claim_until>CURRENT_TIMESTAMP
                """, claim.id(), claim.token(), claim.token()) == 1;
    }

    @Transactional
    public boolean finishCase(Claim claim, Case result, int total) {
        if (claim.parallelCase()) return parallel.complete(claim, serialize(result), total);
        if (claim.retry()) return replaceCase(claim, result, total);
        boolean last = claim.caseIndex() + 1 == total;
        return jdbc.update("""
                UPDATE lab_workflow_evaluation
                   SET case_results=case_results || CAST(? AS jsonb), total_cases=?, capacity_retries=0,
                       status=CASE WHEN evaluation_type='MEETING_NOTES' AND ?='ERROR' THEN 'ERROR'
                         WHEN NOT ? THEN 'PENDING'
                         WHEN ?='ERROR' OR case_results @> '[{"status":"ERROR"}]'::jsonb
                                        OR case_results @> '[{"status":"REVIEW_REQUIRED"}]'::jsonb THEN 'ERROR'
                         WHEN ?='FAILED' OR case_results @> '[{"status":"FAILED"}]'::jsonb THEN 'FAILED'
                         ELSE 'PASSED' END,
                       reason=COALESCE(?, reason), claim_token=NULL, claim_until=NULL, available_at=CURRENT_TIMESTAMP
                 WHERE submitted_run_id=? AND claim_token=? AND status='RUNNING' AND claim_until>CURRENT_TIMESTAMP
                """, serialize(List.of(result)), total, result.status().name(), last, result.status().name(),
                result.status().name(), result.reason(), claim.id(), claim.token()) == 1;
    }

    private boolean replaceCase(Claim claim, Case result, int total) {
        // 重判只替换当前用例。其他用例、顺序及数量以触发前的已保存记录为准。
        return jdbc.update("""
                WITH replacement AS (
                    SELECT submitted_run_id,
                           jsonb_set(case_results, ARRAY[retry_case_index::text], CAST(? AS jsonb), false) AS cases
                      FROM lab_workflow_evaluation
                     WHERE submitted_run_id=? AND claim_token=? AND status='RUNNING' AND claim_until>CURRENT_TIMESTAMP
                       AND retry_case_index=? AND total_cases=? AND jsonb_array_length(case_results)=total_cases
                     FOR UPDATE
                )
                UPDATE lab_workflow_evaluation evaluation
                   SET case_results=replacement.cases,
                       status=CASE WHEN replacement.cases @> '[{"status":"ERROR"}]'::jsonb
                                         OR replacement.cases @> '[{"status":"REVIEW_REQUIRED"}]'::jsonb THEN 'ERROR'
                                   WHEN replacement.cases @> '[{"status":"FAILED"}]'::jsonb THEN 'FAILED'
                                   ELSE 'PASSED' END,
                       reason=(SELECT item->>'reason'
                                 FROM jsonb_array_elements(replacement.cases) WITH ORDINALITY AS items(item, position)
                                WHERE item->>'reason' IS NOT NULL ORDER BY position DESC LIMIT 1),
                       claim_token=NULL, claim_until=NULL, retry_case_index=NULL,
                       capacity_retries=0, available_at=CURRENT_TIMESTAMP
                  FROM replacement WHERE evaluation.submitted_run_id=replacement.submitted_run_id
                """, serialize(result), claim.id(), claim.token(), claim.caseIndex(), total) == 1;
    }

    @Transactional
    public void delay(Claim claim) {
        boolean exhausted = claim.capacityRetries() >= MAX_CAPACITY_RETRIES;
        if (claim.parallelCase()) {
            parallel.delay(claim, exhausted);
            return;
        }
        jdbc.update("""
                UPDATE lab_workflow_evaluation SET status=CASE WHEN ? THEN 'ERROR' ELSE 'PENDING' END,
                    retry_case_index=CASE WHEN ? THEN NULL ELSE retry_case_index END,
                    reason=CASE WHEN ? THEN '运行服务持续繁忙' ELSE reason END,
                    capacity_retries=capacity_retries+1,
                    capacity_refusals=capacity_refusals+1, available_at=CURRENT_TIMESTAMP + INTERVAL '5 seconds',
                    claim_token=NULL, claim_until=NULL
                WHERE submitted_run_id=? AND claim_token=? AND status='RUNNING' AND claim_until>CURRENT_TIMESTAMP
                """, exhausted, exhausted, exhausted, claim.id(), claim.token());
    }

    @Transactional
    public void finish(Claim claim, Status status, String reason) {
        if (claim.parallelCase()) {
            parallel.abort(claim, reason);
            return;
        }
        jdbc.update("""
                UPDATE lab_workflow_evaluation SET status=?, claim_token=NULL, claim_until=NULL, retry_case_index=NULL, reason=?
                WHERE submitted_run_id=? AND claim_token=? AND status='RUNNING' AND claim_until>CURRENT_TIMESTAMP
                """, status.name(), reason, claim.id(), claim.token());
    }

    private List<Case> parseCases(String value) {
        try {
            return mapper.readValue(value, new TypeReference<>() {});
        } catch (JsonProcessingException invalid) {
            throw new IllegalStateException("无法读取工作流判题记录", invalid);
        }
    }

    private String serialize(Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (JsonProcessingException invalid) {
            throw new IllegalStateException("无法保存工作流判题记录", invalid);
        }
    }

    record State(Status status, List<Case> cases, Integer totalCases, String reason, String reviewReason,
                 UUID reviewerId, Kind kind, String rawCases, String studentFeedback) {}
    record Candidate(UUID id, Kind kind, Integer retryIndex, int completed, int retries) {}
    public record Claim(UUID id, UUID token, int caseIndex, int capacityRetries, Kind kind, boolean retry, boolean parallelCase) {
        public Claim(UUID id, UUID token, int caseIndex, int capacityRetries, Kind kind, boolean retry) {
            this(id, token, caseIndex, capacityRetries, kind, retry, false);
        }
    }
}
