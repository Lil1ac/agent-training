package com.agent.training.lab.core.evaluation;

import org.springframework.jdbc.core.JdbcTemplate;

import java.util.UUID;

import static com.agent.training.lab.core.evaluation.MeetingNotesEvaluationStore.Candidate;
import static com.agent.training.lab.core.evaluation.MeetingNotesEvaluationStore.Claim;

/** 独立用例共用整卷的行锁，短事务内更新租约、证据与整卷投影，网络执行始终在事务外。 */
final class ParallelEvaluationCases {
    private final JdbcTemplate jdbc;

    ParallelEvaluationCases(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    Claim claim(Candidate answer, UUID token) {
        // 接管旧答卷时保留已判前缀。已知总数就展开其余用例，首次提交先领首例以读取冻结配置。
        jdbc.update("""
                INSERT INTO lab_workflow_evaluation_case(submitted_run_id, case_index, status, result, capacity_retries)
                SELECT e.submitted_run_id, i, CASE WHEN i<? THEN 'DONE' ELSE 'PENDING' END,
                       e.case_results->i, CASE WHEN i=? THEN e.capacity_retries ELSE 0 END
                  FROM lab_workflow_evaluation e CROSS JOIN LATERAL generate_series(0, GREATEST(?, e.total_cases-1)) i
                 WHERE e.submitted_run_id=? AND NOT EXISTS
                       (SELECT 1 FROM lab_workflow_evaluation_case WHERE submitted_run_id=e.submitted_run_id)
                """, answer.completed(), answer.completed(), answer.completed(), answer.id());
        Claim claim = jdbc.queryForObject("""
                UPDATE lab_workflow_evaluation_case SET status='RUNNING', claim_token=?, prepared_token=?,
                       claim_until=clock_timestamp() + INTERVAL '3 minutes'
                 WHERE submitted_run_id=? AND case_index=(
                       SELECT case_index FROM lab_workflow_evaluation_case
                        WHERE submitted_run_id=? AND status='PENDING' AND available_at<=statement_timestamp()
                        ORDER BY case_index LIMIT 1)
                RETURNING case_index, capacity_retries, grade_only
                """, (row, i) -> new Claim(answer.id(), token, row.getInt(1), row.getInt(2), answer.kind(), false, true,
                row.getBoolean(3)),
                token, token, answer.id(), answer.id());
        jdbc.update("""
                UPDATE lab_workflow_evaluation SET status='RUNNING', available_at=statement_timestamp()
                 WHERE submitted_run_id=?
                """, answer.id());
        return claim;
    }

    boolean start(Claim claim, int total) {
        if (!lockAnswer(claim.id())) return false;
        int started = jdbc.update("""
                UPDATE lab_workflow_evaluation_case SET prepared_token=NULL,
                       claim_until=clock_timestamp() + INTERVAL '3 minutes'
                 WHERE submitted_run_id=? AND case_index=? AND status='RUNNING' AND claim_token=?
                   AND prepared_token=? AND claim_until>clock_timestamp()
                """, claim.id(), claim.caseIndex(), claim.token(), claim.token());
        if (started == 0) return false;
        if (total > 0) expand(claim.id(), total);
        jdbc.update("""
                UPDATE lab_workflow_evaluation SET first_started_at=COALESCE(first_started_at,clock_timestamp())
                 WHERE submitted_run_id=? AND first_started_at IS NULL
                """, claim.id());
        return true;
    }

    private void expand(UUID id, int total) {
        // 总数来自冻结发布版本。首例获准执行前发布剩余用例，其他实例即可同时领取。
        jdbc.update("""
                INSERT INTO lab_workflow_evaluation_case(submitted_run_id,case_index)
                SELECT ?, i FROM generate_series(0, ?) i WHERE NOT EXISTS (
                    SELECT 1 FROM lab_workflow_evaluation_case WHERE submitted_run_id=? AND case_index=?)
                ON CONFLICT DO NOTHING
                """, id, total - 1, id, total - 1);
        jdbc.update("UPDATE lab_workflow_evaluation SET total_cases=? WHERE submitted_run_id=? AND total_cases IS NULL", total, id);
    }

    boolean releaseForGrading(Claim claim, String fallback) {
        if (!lockAnswer(claim.id())) return false;
        // result 先存一份只供异常收尾的展示副本。正常评分会覆盖它，未结算时不计入已完成前缀。
        return jdbc.update("""
                UPDATE lab_workflow_evaluation_case
                   SET status='PENDING', claim_token=NULL, claim_until=NULL, capacity_retries=0, grade_only=TRUE,
                       available_at=clock_timestamp(), result=CAST(? AS jsonb)
                 WHERE submitted_run_id=? AND case_index=? AND status='RUNNING' AND claim_token=?
                   AND prepared_token IS NULL AND NOT grade_only AND claim_until>clock_timestamp()
                """, fallback, claim.id(), claim.caseIndex(), claim.token()) == 1;
    }

    boolean complete(Claim claim, String result, int total) {
        if (!lockAnswer(claim.id())) return false;
        int changed = jdbc.update("""
                UPDATE lab_workflow_evaluation_case SET status='DONE', result=CAST(? AS jsonb),
                       claim_token=NULL, prepared_token=NULL, claim_until=NULL
                 WHERE submitted_run_id=? AND case_index=? AND status='RUNNING' AND claim_token=? AND claim_until>clock_timestamp()
                """, result, claim.id(), claim.caseIndex(), claim.token());
        if (changed == 0) return false;
        expand(claim.id(), total);
        publish(claim.id());
        return true;
    }

    void delay(Claim claim, boolean exhausted) {
        if (!lockAnswer(claim.id())) return;
        int changed = jdbc.update("""
                UPDATE lab_workflow_evaluation_case SET status=CASE WHEN ? THEN 'ERROR' ELSE 'PENDING' END,
                       error_reason=CASE WHEN ? THEN '运行服务持续繁忙' END,
                       capacity_retries=capacity_retries+1, available_at=CURRENT_TIMESTAMP + INTERVAL '5 seconds',
                       claim_token=NULL, prepared_token=NULL, claim_until=NULL
                 WHERE submitted_run_id=? AND case_index=? AND status='RUNNING' AND claim_token=? AND claim_until>clock_timestamp()
                """, exhausted, exhausted, claim.id(), claim.caseIndex(), claim.token());
        if (changed == 0) return;
        jdbc.update("UPDATE lab_workflow_evaluation SET capacity_refusals=capacity_refusals+1 WHERE submitted_run_id=?", claim.id());
        publish(claim.id());
    }

    void abort(Claim claim, String reason) {
        if (!lockAnswer(claim.id())) return;
        int changed = jdbc.update("""
                UPDATE lab_workflow_evaluation_case SET status='ERROR', error_reason=?, claim_token=NULL,
                       prepared_token=NULL, claim_until=NULL
                 WHERE submitted_run_id=? AND case_index=? AND status='RUNNING' AND claim_token=? AND claim_until>clock_timestamp()
                """, reason, claim.id(), claim.caseIndex(), claim.token());
        if (changed > 0) publish(claim.id());
    }

    void recoverExpired() {
        var expired = jdbc.queryForList("""
                SELECT e.submitted_run_id FROM lab_workflow_evaluation e WHERE e.status='RUNNING' AND EXISTS (
                    SELECT 1 FROM lab_workflow_evaluation_case c WHERE c.status='RUNNING'
                       AND c.claim_until<=CURRENT_TIMESTAMP AND c.submitted_run_id=e.submitted_run_id)
                ORDER BY e.submitted_run_id FOR UPDATE OF e SKIP LOCKED
                """, UUID.class);
        for (UUID id : expired) {
            // 准备阶段可重新领取。已经越过外部执行边界的用例保留不确定结论，不自动重放。
            jdbc.update("""
                    UPDATE lab_workflow_evaluation_case
                       SET status=CASE WHEN prepared_token=claim_token THEN 'PENDING' ELSE 'ERROR' END,
                           error_reason=CASE WHEN prepared_token IS NULL THEN '判题运行终态未能确认' END,
                           claim_token=NULL, prepared_token=NULL, claim_until=NULL, available_at=CURRENT_TIMESTAMP
                     WHERE submitted_run_id=? AND status='RUNNING' AND claim_until<=CURRENT_TIMESTAMP
                    """, id);
            publish(id);
        }
    }

    private boolean lockAnswer(UUID id) {
        return !jdbc.queryForList("""
                SELECT 1 FROM lab_workflow_evaluation WHERE submitted_run_id=?
                  AND status='RUNNING' AND claim_token IS NULL FOR UPDATE
                """, Integer.class, id).isEmpty();
    }

    void publish(UUID id) {
        // 裁判退出时原答卷已经提交。仅这一例标记评分异常，不能据此取消同卷其他学生图的执行。
        jdbc.update("""
                UPDATE lab_workflow_evaluation_case
                   SET status='DONE', result=result || jsonb_build_object(
                       'reason', COALESCE(error_reason,'语义评分中断，已保留原作答')), error_reason=NULL
                 WHERE submitted_run_id=? AND status='ERROR' AND grade_only AND result IS NOT NULL
                """, id);
        // 无法确认一例的终态时，撤销尚未起跑的同卷租约；已启动的兄弟用例仍占位并可交回证据。
        jdbc.update("""
                UPDATE lab_workflow_evaluation_case SET status='PENDING', claim_token=NULL, prepared_token=NULL, claim_until=NULL
                 WHERE submitted_run_id=? AND status='RUNNING' AND prepared_token IS NOT NULL
                   AND EXISTS (SELECT 1 FROM lab_workflow_evaluation_case WHERE submitted_run_id=? AND status='ERROR')
                """, id, id);
        String status = jdbc.queryForObject("""
                WITH cases AS MATERIALIZED (
                    SELECT * FROM lab_workflow_evaluation_case WHERE submitted_run_id=?
                ), counts AS (
                    SELECT count(*) FILTER (WHERE status='RUNNING') AS running,
                           count(*) FILTER (WHERE status='PENDING') AS pending,
                           bool_or(status='ERROR') AS aborted,
                           min(case_index) FILTER (WHERE status<>'DONE' OR result IS NULL) AS first_missing,
                           bool_or(result->>'status'='FAILED') AS failed,
                           bool_or(result->>'status' IN ('ERROR','REVIEW_REQUIRED')) AS unresolved
                      FROM cases
                )
                UPDATE lab_workflow_evaluation e
                   SET status=CASE WHEN running>0 THEN 'RUNNING' WHEN aborted THEN 'ERROR'
                                   WHEN pending>0 THEN 'PENDING' WHEN unresolved THEN 'ERROR'
                                   WHEN failed THEN 'FAILED' ELSE 'PASSED' END,
                       reason=COALESCE((SELECT error_reason FROM cases WHERE error_reason IS NOT NULL ORDER BY case_index LIMIT 1),
                           (SELECT result->>'reason' FROM cases WHERE status='DONE' AND result->>'reason' IS NOT NULL
                             ORDER BY case_index DESC LIMIT 1),
                           e.reason),
                       case_results=COALESCE((SELECT jsonb_agg(
                           COALESCE(result,jsonb_build_object('name','用例 ' || (case_index+1),'status','ERROR',
                               'inputs','{}'::jsonb,'checks','[]'::jsonb,'reason',COALESCE(error_reason,'同卷评测中止，该用例尚无运行证据')))
                           ORDER BY case_index) FROM cases
                           WHERE case_index < COALESCE(first_missing,2147483647)
                              OR (aborted AND running=0 AND case_index<e.total_cases)), '[]'::jsonb)
                  FROM counts WHERE e.submitted_run_id=?
                RETURNING e.status
                """, String.class, id, id);
        // 终态证据已冻结在原答卷。清除临时调度行，使教师显式重新评测可以开始新的一轮。
        if (!"RUNNING".equals(status) && !"PENDING".equals(status)) {
            jdbc.update("DELETE FROM lab_workflow_evaluation_case WHERE submitted_run_id=?", id);
        }
    }
}
