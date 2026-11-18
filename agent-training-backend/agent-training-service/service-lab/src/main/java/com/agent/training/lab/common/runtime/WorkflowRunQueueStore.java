package com.agent.training.lab.common.runtime;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.lab.common.progress.entity.StudentTaskProgress;
import com.dify.infra.console.request.DifyWorkflowRunRequest;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import java.util.Map;
import java.util.UUID;
import java.util.List;
import java.nio.charset.StandardCharsets;
import org.springframework.http.codec.ServerSentEvent;

/** 持久化排队的事务边界：容量检查与写入必须在同一个短事务中完成。 */
@Repository
@RequiredArgsConstructor
public class WorkflowRunQueueStore {
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    private final WorkflowRunStore runs;
    private final WorkflowRunQueueProperties settings;

    public record Payload(String appMode, DifyWorkflowRunRequest request, Object traceInputs) {}
    public record Claim(WorkflowRun run, UUID token, Map<String,Object> graph, Payload payload) {}
    public record Event(long id, String type, String data) {}

    public boolean enabled() { return settings.isEnabled(); }

    public boolean hasPending(UUID userId) {
        return enabled() && hasPendingRun(userId);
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
                    ORDER BY e.id LIMIT 5000)
                """);
    }

    public boolean manages(UUID id) {
        return enabled() && Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT queue_payload IS NOT NULL FROM lab_workflow_run WHERE id=?",Boolean.class,id));
    }

    /** 只标记本领取者的不确定结果，不允许迟到工作线程影响后一次领取。 */
    public boolean markUncertain(Claim claim) {
        return jdbc.update("""
                UPDATE lab_workflow_run SET status='UNKNOWN',finished_at=CURRENT_TIMESTAMP
                 WHERE id=? AND status='RUNNING' AND queue_claim_token=? AND terminal_event IS NULL
                """,claim.run().id(),claim.token())==1;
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
                RETURNING r.id, r.user_id, r.mode, r.graph_data, r.queue_payload
                """, (row, index) -> new Claim(runs.find(row.getObject("id", UUID.class),
                        row.getObject("user_id", UUID.class), row.getString("mode")), token,
                        read(row.getString("graph_data"), Map.class), read(row.getString("queue_payload"), Payload.class)),
                settings.getMaxWaiting(), settings.getMaxActive(), allowWaiting, token, settings.getClaimSeconds());
        return claims.isEmpty() ? null : claims.get(0);
    }

    public boolean beginDispatch(Claim claim) { return runs.beginQueuedDispatch(claim.run().id(),claim.token()); }

    /** 已受理的单可以让出执行位。保留原截止时间，过期租约或取消后的旧领取者不能改写状态。 */
    public boolean deferForQuota(Claim claim, long waitMillis) {
        return jdbc.update("""
                UPDATE lab_workflow_run SET status='QUEUED', queue_claim_token=NULL, queue_claim_until=NULL,
                    queue_available_at=LEAST(queue_deadline, statement_timestamp() + ? * INTERVAL '1 millisecond')
                WHERE id=? AND status='CLAIMED' AND queue_claim_token=? AND queue_claim_until>statement_timestamp()
                """, waitMillis, claim.run().id(), claim.token()) == 1;
    }

    /** 仅用于引擎在 workflow_started 之前明确返回 runtime_busy 的情况。 */
    @Transactional
    public void capacityRejected(Claim claim) {
        lockBudget();
        var rows=jdbc.queryForList("""
                SELECT stop_requested_at IS NOT NULL AS stopped,queue_deadline<=CURRENT_TIMESTAMP AS expired
                 FROM lab_workflow_run WHERE id=? AND queue_claim_token=? AND status='RUNNING' FOR UPDATE
                """,claim.run().id(),claim.token());
        if (rows.isEmpty()) return;
        if (Boolean.TRUE.equals(rows.get(0).get("stopped"))) {
            runs.recordTerminal(claim.run().id(),WorkflowRun.Status.STOPPED,
                    "{\"event\":\"workflow_finished\",\"data\":{\"status\":\"stopped\",\"reason\":\"queue_cancelled\"}}",null);
            return;
        }
        boolean expired=Boolean.TRUE.equals(rows.get(0).get("expired"));
        if (expired || occupancy().waiting() >= settings.getMaxWaiting()) {
            runs.recordTerminal(claim.run().id(),WorkflowRun.Status.FAILED,json(Map.of("event","error",
                    "code",expired?"run_queue_timeout":"run_queue_full","message",expired?"等待运行超时":"引擎忙且等待队列已满")),null);
            return;
        }
        jdbc.update("""
                UPDATE lab_workflow_run SET status='QUEUED',queue_claim_token=NULL,queue_claim_until=NULL,
                    dispatched_at=NULL,queue_available_at=CURRENT_TIMESTAMP+INTERVAL '500 milliseconds'
                 WHERE id=? AND queue_claim_token=?
                """,claim.run().id(),claim.token());
    }

    @Transactional
    public void appendEvent(Claim claim, ServerSentEvent<String> event) {
        if (event.data()==null || event.data().isBlank()) return;
        int bytes = event.data().getBytes(StandardCharsets.UTF_8).length;
        int updated = jdbc.update("""
                UPDATE lab_workflow_run SET queue_event_count=queue_event_count+1,queue_event_bytes=queue_event_bytes+?
                 WHERE id=? AND queue_claim_token=? AND queue_event_count<? AND queue_event_bytes+?<=?
                """,bytes,claim.run().id(),claim.token(),settings.getMaxEventsPerRun(),bytes,settings.getMaxEventBytesPerRun());
        if (updated!=1) throw new BusinessException("run_stream_limit", "运行事件超过中继上限或领取已失效，请查询运行审计");
        jdbc.update("INSERT INTO lab_run_queue_event(run_id,event_type,data) VALUES(?,?,?)",claim.run().id(),event.event(),event.data());
    }

    public List<Event> eventsAfter(UUID runId,long cursor) {
        return jdbc.query("SELECT id,event_type,data FROM lab_run_queue_event WHERE run_id=? AND id>? ORDER BY id LIMIT 128",
                (row,i)->new Event(row.getLong("id"),row.getString("event_type"),row.getString("data")),runId,cursor);
    }

    @Transactional
    public WorkflowRun enqueue(StudentTaskProgress progress, WorkflowRunKey key, Payload payload) {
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
        // 已受理运行因配额让位后，等待数可能短暂超过普通等待位；总受理数仍有硬上限。
        if (usage.waiting() + usage.occupied() >= settings.getMaxWaiting() + settings.getMaxActive()
                || (!hasSlot && waiting >= settings.getMaxWaiting())) {
            throw new BusinessException("run_queue_full", "等待队列已满，请稍后重新运行");
        }
        if (hasPendingRun(progress.getUserId())) {
            throw new BusinessException("workflow_running", "已有运行正在等待或执行，请先停止该运行");
        }

        WorkflowRun run = runs.insert(progress, key);
        // 占位与冻结入参同事务提交。派发器领取令牌后才会发起引擎请求。
        jdbc.update("""
                UPDATE lab_workflow_run SET status = ?, queue_payload = ?::jsonb,
                    queue_deadline = CURRENT_TIMESTAMP + make_interval(secs => ?),
                    queue_available_at = CURRENT_TIMESTAMP
                WHERE id = ?
                """, hasSlot ? "CLAIMED" : "QUEUED", json(payload), settings.getMaxWaitSeconds(), run.id());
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

    private String json(Object value) {
        try { return mapper.writeValueAsString(value); }
        catch (JsonProcessingException error) { throw new IllegalArgumentException("Invalid queued run payload", error); }
    }

    private <T> T read(String value, Class<T> type) {
        try { return mapper.readValue(value,type); }
        catch (JsonProcessingException error) { throw new IllegalStateException("Invalid stored queue payload",error); }
    }
}
