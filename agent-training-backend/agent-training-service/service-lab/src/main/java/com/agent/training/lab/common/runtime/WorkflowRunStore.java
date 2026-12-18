package com.agent.training.lab.common.runtime;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.execution.dto.ExecutionTraceDTO;
import com.agent.training.execution.dto.RunAuditPayload;
import com.agent.training.lab.common.progress.entity.StudentTaskProgress;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Repository
public class WorkflowRunStore {

    /** 超出执行预算后仅供写回或核对终态使用。Java 恢复不得把这段时间当成新执行预算。 */
    public static final int RECONCILE_GRACE_SECONDS = 60;

    private static final String RUN_FIELDS = """
            id, run_sequence, progress_id, user_id, task_id, task_version_id, mode, request_hash, graph_revision, base_run_id,
            status, terminal_event, audit_delivered_at IS NOT NULL AS audit_delivered,
            stop_requested_at IS NOT NULL AS stop_requested
            """;

    private static final RowMapper<WorkflowRun> RUN_MAPPER = (row, index) -> new WorkflowRun(
            row.getObject("id", UUID.class), row.getLong("run_sequence"),
            row.getObject("progress_id", UUID.class), row.getObject("user_id", UUID.class),
            row.getObject("task_id", UUID.class), row.getString("mode"), row.getString("request_hash"),
            row.getLong("graph_revision"), WorkflowRun.Status.valueOf(row.getString("status")),
            row.getString("terminal_event"), row.getBoolean("audit_delivered"),
            row.getBoolean("stop_requested"), row.getObject("task_version_id", UUID.class),
            row.getObject("base_run_id", UUID.class));

    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    private final long reconcileSeconds;

    public WorkflowRunStore(JdbcTemplate jdbc, ObjectMapper mapper,
                            @Value("${workflow.runtime.timeout-seconds:180}") long timeoutSeconds) {
        this.jdbc = jdbc;
        this.mapper = mapper;
        this.reconcileSeconds = timeoutSeconds + RECONCILE_GRACE_SECONDS;
    }

    public WorkflowRun findExisting(UUID userId, UUID taskId, String mode, WorkflowRunKey key) {
        WorkflowRun run = first(jdbc.query("SELECT " + RUN_FIELDS + """
                 FROM lab_workflow_run WHERE user_id = ? AND task_id = ? AND mode = ? AND request_id = ?
                   AND exam_id IS NOT DISTINCT FROM CAST(? AS uuid)
                """, RUN_MAPPER, userId, taskId, mode, key.requestId(), com.agent.training.lab.exam.ExamWorkspace.id()));
        if (run != null && !run.requestHash().equals(key.fingerprint())) {
            throw new BusinessException("run_request_conflict", "同一运行请求 ID 已用于不同的参数");
        }
        return run;
    }

    public WorkflowRun find(UUID runId, UUID userId, String mode) {
        return first(jdbc.query("SELECT " + RUN_FIELDS + """
                 FROM lab_workflow_run WHERE id = ? AND user_id = ? AND mode = ?
                """, RUN_MAPPER, runId, userId, mode));
    }

    public WorkflowRun latestForGraph(StudentTaskProgress progress) {
        return first(jdbc.query("SELECT " + RUN_FIELDS + """
                 FROM lab_workflow_run
                 WHERE progress_id = ? AND graph_revision = ?
                 ORDER BY run_sequence DESC LIMIT 1
                """, RUN_MAPPER, progress.getId(), progress.getGraphRevision()));
    }

    public boolean matchesSavedGraph(UUID progressId, String graph) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT graph_data = CAST(? AS jsonb) FROM student_workflow WHERE id = ?
                """, Boolean.class, graph, progressId));
    }

    /** 由交卷事务写入；后续重置只清除学生进度的交卷指针。 */
    public void recordSubmission(UUID runId) {
        jdbc.update("""
                INSERT INTO lab_workflow_submission (submitted_run_id) VALUES (?)
                ON CONFLICT (submitted_run_id) DO NOTHING
                """, runId);
    }

    public List<Submission> listSubmissions(UUID taskId, UUID userId) {
        return jdbc.query("""
                SELECT DISTINCT ON (run.task_id, run.user_id, run.mode)
                    submission.submitted_run_id, run.user_id, run.task_id, run.mode, submission.submitted_at,
                    evaluation.status AS evaluation_status
                FROM lab_workflow_submission submission
                JOIN lab_workflow_run run ON run.id = submission.submitted_run_id
                LEFT JOIN lab_workflow_evaluation evaluation ON evaluation.submitted_run_id = submission.submitted_run_id
                WHERE run.exam_id IS NULL AND (CAST(? AS uuid) IS NULL OR run.task_id = ?)
                  AND (CAST(? AS uuid) IS NULL OR run.user_id = ?)
                  AND run.status = 'SUCCEEDED'
                ORDER BY run.task_id, run.user_id, run.mode, submission.submitted_at DESC, run.run_sequence DESC
                """, (row, index) -> readSubmission(row), taskId, taskId, userId, userId);
    }

    public UUID previousSubmissionId(Submission current) {
        // 顺序与进度页一致。跨进度重置查同一学生、任务和模式，只计入正式交卷。
        return first(jdbc.query("""
                SELECT run.id FROM lab_workflow_run run
                JOIN lab_workflow_submission submission ON submission.submitted_run_id = run.id
                WHERE run.user_id = ? AND run.task_id = ? AND run.mode = ? AND run.status = 'SUCCEEDED'
                  AND run.exam_id IS NOT DISTINCT FROM (SELECT exam_id FROM lab_workflow_run WHERE id=?)
                  AND (submission.submitted_at, run.run_sequence) < (?, (SELECT run_sequence FROM lab_workflow_run WHERE id = ?))
                ORDER BY submission.submitted_at DESC, run.run_sequence DESC
                LIMIT 1
                """, (row, index) -> row.getObject(1, UUID.class), current.userId(), current.taskId(),
                current.mode(), current.submittedRunId(), current.submittedAt(), current.submittedRunId()));
    }

    /** 判题不加载审计轨迹，评分阶段只需身份和版本，避免重新读取或解析大型学生图。 */
    public EvaluationSubmission forEvaluation(UUID runId, boolean includeGraph) {
        return first(jdbc.query("""
                SELECT r.user_id, r.task_id, r.task_version_id,
                         CASE WHEN ? THEN r.graph_data END AS graph_data,
                         CASE WHEN ? THEN r.dag_bindings END AS dag_bindings
                  FROM lab_workflow_submission s JOIN lab_workflow_run r ON r.id=s.submitted_run_id
                 WHERE s.submitted_run_id=? AND r.status='SUCCEEDED'
                  AND (r.mode='standard' OR (r.mode='experiment' AND r.exam_id IS NULL AND s.practice IS NOT NULL))
                """, (row, index) -> new EvaluationSubmission(row.getObject("user_id", UUID.class),
                row.getObject("task_id", UUID.class), row.getObject("task_version_id", UUID.class),
                row.getString("graph_data"),
                  row.getString("dag_bindings")), includeGraph, includeGraph, runId));
    }

    public record EvaluationSubmission(UUID userId, UUID taskId, UUID taskVersionId, String graphData,
                                       String bindings) {}

    public SubmissionEvidence findSubmission(UUID runId) {
        return first(jdbc.query("""
                SELECT submission.submitted_run_id, run.user_id, run.task_id, run.mode, submission.submitted_at,
                    run.progress_id, run.task_version_id, run.graph_data, run.finished_at, run.terminal_event,
                       run.chat_id IS NOT NULL AS chat,
                    run.audit_payload, run.audit_delivered_at IS NOT NULL AS audit_delivered,
                    evaluation.status AS evaluation_status
                FROM lab_workflow_submission submission
                JOIN lab_workflow_run run ON run.id = submission.submitted_run_id
                LEFT JOIN lab_workflow_evaluation evaluation ON evaluation.submitted_run_id = submission.submitted_run_id
                WHERE submission.submitted_run_id = ? AND run.status = 'SUCCEEDED'
                """, (row, index) -> new SubmissionEvidence(readSubmission(row),
                row.getObject("progress_id", UUID.class), row.getObject("task_version_id", UUID.class),
                row.getString("graph_data"), row.getObject("finished_at", OffsetDateTime.class),
                row.getString("terminal_event"), row.getString("audit_payload"), row.getBoolean("audit_delivered"),
                row.getBoolean("chat")), runId));
    }

    private static Submission readSubmission(ResultSet row) throws SQLException {
        return new Submission(row.getObject("submitted_run_id", UUID.class), row.getObject("user_id", UUID.class),
                row.getObject("task_id", UUID.class), row.getString("mode"),
                row.getObject("submitted_at", OffsetDateTime.class), row.getString("evaluation_status"));
    }

    public record Submission(UUID submittedRunId, UUID userId, UUID taskId, String mode, OffsetDateTime submittedAt,
                             String evaluationStatus) {}

    public record SubmissionEvidence(Submission submission, UUID progressId, UUID taskVersionId, String graphData,
                                     OffsetDateTime finishedAt, String terminalEvent,
                                     String auditPayload, boolean auditDelivered, boolean chat) {}

    /** 在持有进度行锁的事务内调用，确保同一进度的序号与受理顺序一致。 */
    public WorkflowRun insert(StudentTaskProgress progress, WorkflowRunKey key) {
        return jdbc.queryForObject("""
                INSERT INTO lab_workflow_run (id, progress_id, user_id, task_id, mode, request_id, request_hash,
                    graph_revision, graph_data, task_version_id, status, reconcile_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, CAST(? AS jsonb), ?, 'RUNNING',
                    CURRENT_TIMESTAMP + make_interval(secs => ?))
                RETURNING
                """ + RUN_FIELDS, RUN_MAPPER, UUID.randomUUID(), progress.getId(), progress.getUserId(),
                progress.getTaskId(), progress.getMode(), key.requestId(), key.fingerprint(), progress.getGraphRevision(),
                progress.getGraphData(), progress.getTaskVersionId(), reconcileSeconds);
    }

    /** 只在受理事务中调用。运行图来自已保存的进度，输入与资源来自同一次预校验。 */
    public WorkflowRun freeze(WorkflowRun run, WorkflowRunQueueStore.Payload payload) {
        try {
            String bindings = mapper.writeValueAsString(payload.bindings());
            var base = payload.request().getBaseRunId();
            if (base != null) validateBaseline(run, payload.appMode(), base);
            var chat = com.agent.training.lab.common.runtime.student.Conversation.reserve(jdbc, run, payload, bindings);
            if (jdbc.update("""
                    UPDATE lab_workflow_run SET dag_input=?::jsonb,
                           dag_bindings=?::jsonb, dag_lease_until=CURRENT_TIMESTAMP,
                           base_run_id=?, chat_id=?, chat_parent_id=?, chat_turn=?
                    WHERE id=? AND task_version_id IS NOT NULL AND dag_input IS NULL
                    """, mapper.writeValueAsString(payload.request().getInputs()),
                    bindings, base, chat.id(), chat.parent(), chat.active() ? chat.turn() : null, run.id()) != 1) {
                throw new BusinessException("bad_workflow_version", "缺少可用的工作流发布版本");
            }
            return find(run.id(), run.userId(), run.mode());
        } catch (JsonProcessingException invalid) {
            throw new BusinessException("bad_run_request", "无法保存工作流输入");
        }
    }

    private void validateBaseline(WorkflowRun run, String appMode, UUID base) {
        // 与保存图共用进度行锁。重置、换版、跨考试和超时均不可复用，统一错误避免暴露其他运行是否存在。
        if (!"workflow".equals(appMode) || !Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS(
                    SELECT 1 FROM lab_workflow_run r
                    JOIN student_workflow p ON p.id=r.progress_id AND p.user_id=r.user_id AND p.mode=r.mode
                      AND p.task_id=r.task_id AND p.task_version_id=r.task_version_id
                    WHERE r.id=? AND r.progress_id=? AND r.user_id=? AND r.task_id=? AND r.mode=?
                      AND r.task_version_id=? AND p.deleted=0 AND r.exam_id IS NULL AND p.exam_id IS NULL
                      AND r.graph_revision>=p.replay_floor AND r.chat_id IS NULL AND r.status='SUCCEEDED'
                      AND r.finished_at>clock_timestamp()-interval '55 minutes' AND r.queue_event_count>0
                      AND r.run_sequence<?)
                """, Boolean.class, base, run.progressId(), run.userId(), run.taskId(), run.mode(),
                run.taskVersionId(), run.sequence()))) {
            throw new BusinessException("run_baseline_unavailable", "增量基线不可用或已过期，请完整运行一次");
        }
    }

    /** 仅有效领取者能开始派发。Java 交接后立即注销派发令牌，节点写回只接受独立的 dag_token。 */
    public boolean beginQueuedDispatch(UUID id, UUID token) {
        return jdbc.update("""
                UPDATE lab_workflow_run SET status='RUNNING', dispatched_at=CURRENT_TIMESTAMP,
                    dispatch_attempts=dispatch_attempts+1,
                    queue_claim_token=NULL,
                    queue_claim_until=NULL,
                    reconcile_at=CURRENT_TIMESTAMP+make_interval(secs=>?)
                 WHERE id=? AND status='CLAIMED' AND queue_claim_token=?
                   AND queue_claim_until>CURRENT_TIMESTAMP AND queue_deadline>CURRENT_TIMESTAMP
                   AND stop_requested_at IS NULL
                """, reconcileSeconds, id, token) == 1;
    }

    public void requestStop(UUID id) {
        jdbc.update("""
                UPDATE lab_workflow_run
                   SET stop_requested_at = CURRENT_TIMESTAMP,
                       finished_at = CASE WHEN status IN ('QUEUED','CLAIMED') THEN CURRENT_TIMESTAMP ELSE finished_at END,
                       terminal_event = CASE WHEN status IN ('QUEUED','CLAIMED') THEN
                           jsonb_build_object('event','workflow_finished','data',jsonb_build_object(
                               'id',id,'status','stopped','reason','queue_cancelled','outputs','{}'::jsonb))
                           ELSE terminal_event END,
                       status = CASE WHEN status IN ('QUEUED','CLAIMED') THEN 'STOPPED' ELSE status END
                 WHERE id = ? AND terminal_event IS NULL AND stop_requested_at IS NULL
                """, id);
    }

    public int markExpiredRunsUnknown() {
        return jdbc.update("""
                WITH expired AS (
                    SELECT id FROM lab_workflow_run
                     WHERE status = 'RUNNING' AND reconcile_at <= CURRENT_TIMESTAMP
                     ORDER BY reconcile_at LIMIT 100 FOR UPDATE SKIP LOCKED
                )
                UPDATE lab_workflow_run AS run SET status = 'UNKNOWN', finished_at = CURRENT_TIMESTAMP,
                       dag_token=NULL, dag_lease_until=NULL
                  FROM expired WHERE run.id = expired.id
                """);
    }

    public record AuditClaim(UUID runId, UUID token, int attempts, String payload) {}

    /** 领取即提交，远程 Feign 调用期间无需持有数据库锁。 */
    public AuditClaim claimAudit(UUID runId) {
        UUID token = UUID.randomUUID();
        return first(jdbc.query("""
                WITH ready AS (
                    SELECT id FROM lab_workflow_run
                     WHERE audit_payload IS NOT NULL AND audit_next_at <= CURRENT_TIMESTAMP
                       AND (CAST(? AS uuid) IS NULL OR id = ?)
                     ORDER BY audit_next_at, run_sequence LIMIT 1 FOR UPDATE SKIP LOCKED
                )
                UPDATE lab_workflow_run AS run
                   SET audit_token = ?, audit_attempts = audit_attempts + 1,
                       audit_next_at = CURRENT_TIMESTAMP + INTERVAL '60 seconds'
                  FROM ready WHERE run.id = ready.id
                RETURNING run.id, run.audit_attempts, run.audit_payload
                """, (row, index) -> new AuditClaim(row.getObject("id", UUID.class), token,
                row.getInt("audit_attempts"), row.getString("audit_payload")), runId, runId, token));
    }

    public void retryAudit(AuditClaim claim) {
        retryAudit(claim, Integer.MAX_VALUE);
    }

    public void retryAudit(AuditClaim claim, int maxAttempts) {
        int delaySeconds = Math.min(300, 1 << Math.min(claim.attempts(), 9));
        jdbc.update("""
                UPDATE lab_workflow_run
                   SET audit_token = NULL, audit_next_at = CASE WHEN audit_attempts < ?
                       THEN CURRENT_TIMESTAMP + make_interval(secs => ?) END
                 WHERE id = ? AND audit_token = ?
                """, maxAttempts, delaySeconds, claim.runId(), claim.token());
    }

    public void markAuditPublished(AuditClaim claim) {
        jdbc.update("""
                UPDATE lab_workflow_run SET audit_published_at=CURRENT_TIMESTAMP, audit_token=NULL, audit_next_at=NULL
                WHERE id=? AND (audit_token=? OR audit_delivered_at IS NOT NULL)
                """, claim.runId(), claim.token());
    }

    public RunAuditPayload readAudit(UUID id) {
        return first(jdbc.query("""
                SELECT audit_payload,audit_delivered_at IS NOT NULL AS delivered FROM lab_workflow_run
                WHERE id=? AND (audit_payload IS NOT NULL OR audit_delivered_at IS NOT NULL)
                """, (rs, index) -> {
            String payload = rs.getString("audit_payload");
            try {
                return new RunAuditPayload(id, rs.getBoolean("delivered"),
                        payload == null ? null : mapper.readValue(payload, ExecutionTraceDTO.class));
            } catch (JsonProcessingException e) {
                throw new IllegalStateException("无法读取运行审计载荷", e);
            }
        }, id));
    }

    /** 仅重新安排指定的未落库审计。正在发送的领取者保留租约，重放不触碰工作流运行状态。 */
    public boolean replayAudit(UUID id) {
        return jdbc.update("""
                UPDATE lab_workflow_run SET audit_next_at=CURRENT_TIMESTAMP, audit_token=NULL,
                    audit_attempts=0, audit_published_at=NULL
                WHERE id=? AND audit_payload IS NOT NULL AND (audit_token IS NULL OR audit_next_at<=CURRENT_TIMESTAMP)
                """, id) == 1;
    }

    @Transactional
    public void acknowledgeAudit(AuditClaim claim) {
        completeAudit(claim.runId(), claim.token());
    }

    @Transactional
    public void acknowledgePersisted(UUID id) {
        // Execution 的落库事实属于不可变 runId。发送者换租约不会让这份业务回执失效。
        if (!completeAudit(id, null) && !Boolean.TRUE.equals(first(jdbc.query(
                "SELECT audit_delivered_at IS NOT NULL FROM lab_workflow_run WHERE id=?",
                (row, index) -> row.getBoolean(1), id)))) {
            throw new BusinessException("audit_not_found", "未找到该运行的待确认审计");
        }
    }

    private boolean completeAudit(UUID runId, UUID token) {
        var run = first(jdbc.query("""
                UPDATE lab_workflow_run
                   SET audit_payload = NULL, audit_next_at = NULL, audit_token = NULL,
                       audit_delivered_at = CURRENT_TIMESTAMP
                 WHERE id = ? AND audit_payload IS NOT NULL AND (CAST(? AS uuid) IS NULL OR audit_token = ?)
                RETURNING progress_id, run_sequence, graph_revision
                """, (row, index) -> new ProgressPosition(row.getObject("progress_id", UUID.class),
                row.getLong("run_sequence"), row.getLong("graph_revision")), runId, token, token));
        if (run != null) {
            jdbc.update("""
                    UPDATE student_workflow SET last_run_id = ?, last_run_sequence = ?
                     WHERE id = ? AND deleted = 0 AND graph_revision = ? AND last_run_sequence < ?
                    """, runId.toString(), run.sequence(), run.id(), run.revision(), run.sequence());
        }
        return run != null;
    }

    private record ProgressPosition(UUID id, long sequence, long revision) {}

    private String serialize(ExecutionTraceDTO trace) {
        try {
            return mapper.writeValueAsString(trace);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Unable to serialize workflow audit", e);
        }
    }

    private static <T> T first(List<T> rows) {
        return rows.isEmpty() ? null : rows.get(0);
    }
}
