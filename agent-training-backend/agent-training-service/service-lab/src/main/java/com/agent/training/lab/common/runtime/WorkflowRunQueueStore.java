package com.agent.training.lab.common.runtime;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.lab.common.progress.entity.StudentTaskProgress;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import java.util.Map;
import java.util.UUID;
import java.util.List;

/** 持久化排队的事务边界：容量检查与写入必须在同一个短事务中完成。 */
@Repository
@RequiredArgsConstructor
public class WorkflowRunQueueStore {
    private final JdbcTemplate jdbc;
    private final WorkflowRunStore runs;
    private final WorkflowRunQueueProperties settings;

    public record Payload(String appMode, WorkflowRunRequest request,
                          com.agent.training.lab.common.runtime.student.StudentWorkflowEngine.Bindings bindings) {}
    public record Claim(UUID runId, UUID token) {}
    public record Event(long id, String type, String data) {}

    public boolean enabled() { return settings.isEnabled(); }

    public boolean hasPending(UUID userId) {
        return hasPendingRun(userId);
    }

    /** 未启用排队时，在同一受理事务内检查学员互斥和执行预算。 */
    public void checkDirect(UUID userId) {
        jdbc.queryForList("SELECT pg_advisory_xact_lock(hashtextextended(?::text, 791))", userId);
        if (hasPendingRun(userId)) {
            throw new BusinessException("workflow_running", "已有运行正在等待或执行，请先停止该运行");
        }
        // 不使用连接池容量作为执行容量。未启用等待队列时超出预算直接拒绝。
        jdbc.queryForList("SELECT pg_advisory_xact_lock(15116, 791)");
        if (jdbc.queryForObject("""
                SELECT count(*) FROM lab_workflow_run WHERE status='RUNNING'
                """, Integer.class) >= settings.getMaxActive()) {
            throw new BusinessException("runtime_busy", "Java 工作流执行位置已满，请稍后重试");
        }
    }

    private boolean hasPendingRun(UUID userId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM lab_workflow_run WHERE user_id=? AND status IN ('QUEUED','CLAIMED','RUNNING'))
                """, Boolean.class, userId));
    }

    /** 仅删除本功能的短期中继，终态、请求快照和教学审计均保留。每批限制删除量。 */
    public void pruneRelay() {
        jdbc.update("""
                DELETE FROM lab_run_queue_event WHERE id IN (
                    SELECT e.id FROM lab_run_queue_event e JOIN lab_workflow_run r ON r.id=e.run_id
                    WHERE r.status IN ('SUCCEEDED','FAILED','STOPPED','UNKNOWN')
                      AND r.finished_at<CURRENT_TIMESTAMP-INTERVAL '1 hour'
                      AND NOT EXISTS (SELECT 1 FROM lab_workflow_run active
                          WHERE active.base_run_id=r.id AND active.status IN ('QUEUED','CLAIMED','RUNNING'))
                    ORDER BY e.id LIMIT 5000)
                """);
    }

    @Transactional
    public Claim claim() {
        // 已占位的运行只需要领取租约，直接锁运行单，避免与准入事务争用预算行。
        Claim reserved = leaseReadyRun(false);
        if (reserved != null) return reserved;

        // 准入正在更新预算时结束本轮轮询，避免派发器排在准入之后，错过随后提交的已占位单。
        if (!tryLockBudget()) return null;
        expireWaitingRuns();
        return leaseReadyRun(occupancy().occupied() < settings.getMaxActive());
    }

    private Claim leaseReadyRun(boolean allowWaiting) {
        UUID token = UUID.randomUUID();
        var claims = jdbc.query("""
                WITH ready AS (
                    SELECT id FROM lab_workflow_run
                    WHERE queue_deadline > statement_timestamp()
                      AND EXISTS (SELECT 1 FROM lab_run_queue_control WHERE id = 1 AND max_waiting = ? AND max_active = ?)
                      AND ((status = 'CLAIMED' AND (queue_claim_until IS NULL
                              OR queue_claim_until <= statement_timestamp()))
                          OR (? AND status = 'QUEUED' AND queue_available_at <= statement_timestamp()))
                    ORDER BY (status = 'CLAIMED') DESC, run_sequence
                    LIMIT 1 FOR UPDATE SKIP LOCKED
                )
                UPDATE lab_workflow_run r SET status = 'CLAIMED', queue_claim_token = ?,
                    queue_claim_until = statement_timestamp() + make_interval(secs => ?)
                FROM ready WHERE r.id = ready.id
                RETURNING r.id
                """, (row, index) -> new Claim(row.getObject("id", UUID.class), token),
                settings.getMaxWaiting(), settings.getMaxActive(), allowWaiting, token, settings.getClaimSeconds());
        return claims.isEmpty() ? null : claims.get(0);
    }

    public boolean beginDispatch(Claim claim) {
        return runs.beginQueuedDispatch(claim.runId(), claim.token());
    }
    public List<Event> eventsAfter(UUID runId,long cursor) {
        return jdbc.query("SELECT id,event_type,data FROM lab_run_queue_event WHERE run_id=? AND id>? ORDER BY id LIMIT 128",
                (row,i)->new Event(row.getLong("id"),row.getString("event_type"),row.getString("data")),runId,cursor);
    }

    @Transactional
    public WorkflowRun enqueue(StudentTaskProgress progress, WorkflowRunKey key) {
        lockBudget();
        expireWaitingRuns();

        var usage = occupancy();
        int available = settings.getMaxActive() - usage.occupied();
        int waiting = usage.waiting();
        if (available > 0 && waiting > 0) {
            // 先给已到场且可派发的运行占位，再考虑新请求，保持原队列顺序。
            int reserved = reserveWaitingRuns(available);
            available -= reserved;
            waiting -= reserved;
        }
        boolean hasSlot = available > 0;
        // 先校验总受理上限，再判断新请求是否有等待位。
        if (usage.waiting() + usage.occupied() >= settings.getMaxWaiting() + settings.getMaxActive()
                || (!hasSlot && waiting >= settings.getMaxWaiting())) {
            throw new BusinessException("run_queue_full", "等待队列已满，请稍后重新运行");
        }
        if (hasPendingRun(progress.getUserId())) {
            throw new BusinessException("workflow_running", "已有运行正在等待或执行，请先停止该运行");
        }

        WorkflowRun run = runs.insert(progress, key);
        // 输入和资源绑定由准入事务统一冻结，队列不再单独持有一份执行请求。
        jdbc.update("""
                UPDATE lab_workflow_run SET status = ?,
                    queue_deadline = CURRENT_TIMESTAMP + make_interval(secs => ?),
                    queue_available_at = CURRENT_TIMESTAMP
                WHERE id = ?
                """, hasSlot ? "CLAIMED" : "QUEUED", settings.getMaxWaitSeconds(), run.id());
        return runs.find(run.id(), run.userId(), run.mode());
    }

    private void expireWaitingRuns() {
        jdbc.update("""
                UPDATE lab_workflow_run SET status = 'FAILED', finished_at = statement_timestamp(),
                    terminal_event = jsonb_build_object('event','error','code','run_queue_timeout',
                        'message','等待运行超时，请稍后重新运行')
                WHERE status IN ('QUEUED', 'CLAIMED') AND queue_deadline <= statement_timestamp()
                """);
    }

    private record Occupancy(int waiting, int occupied) {}

    private Occupancy occupancy() {
        return jdbc.queryForObject("""
                SELECT count(*) FILTER (WHERE status = 'QUEUED') AS waiting,
                       count(*) FILTER (WHERE status IN ('CLAIMED','RUNNING')) AS occupied
                FROM lab_workflow_run WHERE status IN ('QUEUED','CLAIMED','RUNNING')
                """, (row, index) -> new Occupancy(row.getInt("waiting"), row.getInt("occupied")));
    }

    private int reserveWaitingRuns(int available) {
        return jdbc.update("""
                WITH ready AS (
                    SELECT id FROM lab_workflow_run WHERE status = 'QUEUED'
                      AND queue_available_at <= statement_timestamp() AND queue_deadline > statement_timestamp()
                    ORDER BY run_sequence LIMIT ? FOR UPDATE SKIP LOCKED
                )
                UPDATE lab_workflow_run r SET status = 'CLAIMED', queue_claim_token = NULL, queue_claim_until = NULL
                FROM ready WHERE r.id = ready.id
                """, available);
    }

    private void lockBudget() {
        jdbc.update("INSERT INTO lab_run_queue_control VALUES(1,?,?) ON CONFLICT DO NOTHING",
                settings.getMaxWaiting(), settings.getMaxActive());
        verifyBudget(jdbc.queryForMap("SELECT max_waiting,max_active FROM lab_run_queue_control WHERE id=1 FOR UPDATE"));
    }

    private boolean tryLockBudget() {
        var budgets = jdbc.queryForList("""
                SELECT max_waiting,max_active FROM lab_run_queue_control WHERE id=1 FOR UPDATE SKIP LOCKED
                """);
        if (budgets.isEmpty()) return false;
        verifyBudget(budgets.get(0));
        return true;
    }

    private void verifyBudget(Map<String, Object> budget) {
        if (((Number)budget.get("max_waiting")).intValue() != settings.getMaxWaiting()
                || ((Number)budget.get("max_active")).intValue() != settings.getMaxActive()) {
            throw new IllegalStateException("Lab queue capacity settings disagree with the database budget");
        }
    }
}
