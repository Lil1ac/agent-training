package com.agent.training.lab.core.evaluation;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

import static com.agent.training.lab.core.evaluation.MeetingNotesEvaluation.*;

@Repository
@RequiredArgsConstructor
public class MeetingNotesEvaluationStore {
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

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

    public boolean retryKnowledgeQaCase(UUID submission, int index, String expectedCases) {
        return retryCase(submission, Kind.KNOWLEDGE_QA, index, expectedCases);
    }

    boolean retryCase(UUID submission, Kind kind, int index, String expectedCases) {
        return jdbc.update("""
                UPDATE lab_workflow_evaluation
                   SET status='PENDING', retry_case_index=?, capacity_retries=0, available_at=CURRENT_TIMESTAMP
                 WHERE submitted_run_id=? AND evaluation_type=? AND status='REVIEW_REQUIRED'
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
        jdbc.update("""
                UPDATE lab_workflow_evaluation SET status='REVIEW_REQUIRED', claim_token=NULL, claim_until=NULL,
                    retry_case_index=NULL, reason='判题运行终态未能确认，请教师复核'
                WHERE status='RUNNING' AND claim_until <= CURRENT_TIMESTAMP
                """);
        UUID token = UUID.randomUUID();
        return jdbc.query("""
                WITH next AS (
                    SELECT submitted_run_id FROM lab_workflow_evaluation
                     WHERE status='PENDING' AND available_at <= CURRENT_TIMESTAMP
                       AND NOT EXISTS (SELECT 1 FROM lab_workflow_evaluation WHERE status='RUNNING')
                     ORDER BY available_at, submitted_run_id LIMIT 1 FOR UPDATE SKIP LOCKED
                )
                UPDATE lab_workflow_evaluation evaluation
                   SET status='RUNNING', claim_token=?, claim_until=CURRENT_TIMESTAMP + INTERVAL '3 minutes'
                  FROM next WHERE evaluation.submitted_run_id=next.submitted_run_id
                RETURNING evaluation.submitted_run_id,
                          COALESCE(evaluation.retry_case_index, jsonb_array_length(evaluation.case_results)),
                          evaluation.capacity_retries, evaluation.evaluation_type,
                          evaluation.retry_case_index IS NOT NULL
                """, (row, index) -> new Claim(row.getObject(1, UUID.class), token,
                row.getInt(2), row.getInt(3), Kind.valueOf(row.getString(4)), row.getBoolean(5)),
                token).stream().findFirst().orElse(null);
    }

    public boolean finishCase(Claim claim, Case result, int total) {
        if (claim.retry()) return replaceCase(claim, result, total);
        boolean last = claim.caseIndex() + 1 == total;
        return jdbc.update("""
                UPDATE lab_workflow_evaluation
                   SET case_results=case_results || CAST(? AS jsonb), total_cases=?, capacity_retries=0,
                       status=CASE WHEN evaluation_type='MEETING_NOTES' AND ?='REVIEW_REQUIRED' THEN 'REVIEW_REQUIRED'
                         WHEN NOT ? THEN 'PENDING'
                         WHEN ?='FAILED' OR case_results @> '[{"status":"FAILED"}]'::jsonb THEN 'FAILED'
                         WHEN ?='REVIEW_REQUIRED' OR case_results @> '[{"status":"REVIEW_REQUIRED"}]'::jsonb THEN 'REVIEW_REQUIRED'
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
                       status=CASE WHEN replacement.cases @> '[{"status":"FAILED"}]'::jsonb THEN 'FAILED'
                                   WHEN replacement.cases @> '[{"status":"REVIEW_REQUIRED"}]'::jsonb THEN 'REVIEW_REQUIRED'
                                   ELSE 'PASSED' END,
                       reason=(SELECT item->>'reason'
                                 FROM jsonb_array_elements(replacement.cases) WITH ORDINALITY AS items(item, position)
                                WHERE item->>'reason' IS NOT NULL ORDER BY position DESC LIMIT 1),
                       claim_token=NULL, claim_until=NULL, retry_case_index=NULL,
                       capacity_retries=0, available_at=CURRENT_TIMESTAMP
                  FROM replacement WHERE evaluation.submitted_run_id=replacement.submitted_run_id
                """, serialize(result), claim.id(), claim.token(), claim.caseIndex(), total) == 1;
    }

    public void delay(Claim claim) {
        jdbc.update("""
                UPDATE lab_workflow_evaluation SET status='PENDING', capacity_retries=capacity_retries+1,
                    available_at=CURRENT_TIMESTAMP + INTERVAL '5 seconds', claim_token=NULL, claim_until=NULL
                WHERE submitted_run_id=? AND claim_token=? AND status='RUNNING' AND claim_until>CURRENT_TIMESTAMP
                """, claim.id(), claim.token());
    }

    public void finish(Claim claim, Status status, String reason) {
        jdbc.update("""
                UPDATE lab_workflow_evaluation SET status=?, claim_token=NULL, claim_until=NULL, retry_case_index=NULL, reason=?
                WHERE submitted_run_id=? AND claim_token=? AND status='RUNNING' AND claim_until>CURRENT_TIMESTAMP
                """, status.name(), reason, claim.id(), claim.token());
    }

    public boolean review(UUID submission, UUID reviewer, Status verdict, String reason, String studentFeedback) {
        return jdbc.update("""
                UPDATE lab_workflow_evaluation SET status=?, reviewer_id=?, review_reason=?, student_feedback=?, reviewed_at=CURRENT_TIMESTAMP
                WHERE submitted_run_id=? AND status='REVIEW_REQUIRED' AND evaluation_type='MEETING_NOTES'
                """, verdict.name(), reviewer, reason, studentFeedback, submission) == 1;
    }

    public boolean reviewKnowledgeQa(UUID submission, UUID reviewer, Status verdict, String reason,
                                     List<Case> cases, String expectedCases) {
        return reviewWithCases(submission, Kind.KNOWLEDGE_QA, reviewer, verdict, reason, cases, expectedCases, null);
    }

    boolean reviewWithCases(UUID submission, Kind kind, UUID reviewer, Status verdict, String reason,
                            List<Case> cases, String expectedCases, String studentFeedback) {
        return jdbc.update("""
                UPDATE lab_workflow_evaluation SET status=?, reviewer_id=?, review_reason=?, reviewed_at=CURRENT_TIMESTAMP,
                    case_results=CAST(? AS jsonb), student_feedback=?, reason=NULL
                WHERE submitted_run_id=? AND status='REVIEW_REQUIRED' AND evaluation_type=?
                  AND case_results=CAST(? AS jsonb)
                """, verdict.name(), reviewer, reason, serialize(cases), studentFeedback, submission, kind.name(), expectedCases) == 1;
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
    record Claim(UUID id, UUID token, int caseIndex, int capacityRetries, Kind kind, boolean retry) {}
}
