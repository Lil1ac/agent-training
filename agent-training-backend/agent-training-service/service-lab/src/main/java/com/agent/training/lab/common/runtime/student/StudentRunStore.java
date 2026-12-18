package com.agent.training.lab.common.runtime.student;

import com.agent.training.execution.dto.ExecutionTraceDTO;
import com.agent.training.lab.common.runtime.WorkflowRun;
import com.agent.training.lab.common.runtime.WorkflowRunQueueProperties;
import com.agent.training.lab.common.runtime.WorkflowRunStore;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 运行单上的租约保护节点日志和最终审计。任何一次外部调用都在这些短事务之外。 */
@Repository
@RequiredArgsConstructor
public class StudentRunStore {
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final WorkflowRunStore runs;
    private final WorkflowRunQueueProperties settings;

    public record Claim(WorkflowRun run, UUID token, Map<String, Object> graph, Map<String, Object> inputs,
                        StudentWorkflowEngine.Bindings bindings, int attempt, long startMillis, long deadlineNanos,
                        Conversation chat) {
        public Duration remaining() {
            return Duration.ofNanos(Math.max(0, deadlineNanos - System.nanoTime()));
        }
    }

    public record Event(String type, String node, String key, JsonNode body) {}

    public static final class LeaseLost extends RuntimeException {}
    public static final class EventLimit extends RuntimeException {}

    @Transactional
    @SuppressWarnings("unchecked")
    public Claim claim() {
        var token = UUID.randomUUID();
        // 使用数据库时间裁决跨实例的租约。恢复不会重置最初的执行时限。
        var available = jdbc.query("""
                WITH ready AS (
                    SELECT id FROM lab_workflow_run
                     WHERE status='RUNNING'
                       AND dag_lease_until<=statement_timestamp() AND reconcile_at>statement_timestamp()
                     ORDER BY dag_lease_until,run_sequence LIMIT 1 FOR UPDATE SKIP LOCKED
                )
                UPDATE lab_workflow_run r SET dag_token=?, dag_attempts=dag_attempts+1,
                       dag_lease_until=statement_timestamp()+interval '20 seconds'
                  FROM ready WHERE r.id=ready.id
                RETURNING r.id,r.user_id,r.mode,r.graph_data,r.dag_input,r.dag_bindings,r.dag_attempts,
                          r.chat_id,r.chat_parent_id,r.chat_turn,
                          extract(epoch from coalesce(r.dispatched_at,r.created_at))*1000 AS started,
                          extract(epoch from (r.reconcile_at-statement_timestamp()-make_interval(secs=>?)))*1000 AS remaining
                """, (row, index) -> new Claim(runs.find(row.getObject("id", UUID.class),
                        row.getObject("user_id", UUID.class), row.getString("mode")), token,
                        read(row.getString("graph_data"), Map.class), read(row.getString("dag_input"), Map.class),
                        read(row.getString("dag_bindings"), StudentWorkflowEngine.Bindings.class),
                        row.getInt("dag_attempts"), row.getLong("started"),
                        System.nanoTime() + Duration.ofMillis(row.getLong("remaining")).toNanos(),
                        new Conversation(row.getObject("chat_id", UUID.class), row.getObject("chat_parent_id", UUID.class),
                                row.getInt("chat_turn"))), token,
                WorkflowRunStore.RECONCILE_GRACE_SECONDS);
        return available.isEmpty() ? null : available.get(0);
    }

    public boolean renew(Claim claim) {
        return jdbc.update("""
                UPDATE lab_workflow_run SET dag_lease_until=clock_timestamp()+interval '20 seconds'
                 WHERE id=? AND dag_token=? AND status='RUNNING' AND dag_lease_until>clock_timestamp()
                   AND reconcile_at>clock_timestamp()
                """, claim.run().id(), claim.token()) == 1;
    }

    public boolean stopRequested(Claim claim) {
        var state = jdbc.queryForList("""
                SELECT stop_requested_at IS NOT NULL FROM lab_workflow_run
                 WHERE id=? AND dag_token=? AND status='RUNNING' AND dag_lease_until>clock_timestamp()
                   AND reconcile_at>clock_timestamp()
                """, Boolean.class, claim.run().id(), claim.token());
        if (state.isEmpty()) throw new LeaseLost();
        return state.get(0);
    }

    public Conversation.Snapshot conversation(UUID user, UUID task, String mode, UUID thread) {
        return Conversation.resume(jdbc, user, task, mode, thread);
    }

    List<Conversation.Pair> messages(Claim claim) {
        return claim.chat().history(jdbc, claim.run());
    }

    public List<Event> history(Claim claim) {
        return jdbc.query("""
                SELECT event_type,dag_node_id,dag_fingerprint,data FROM lab_run_queue_event
                 WHERE run_id=? AND dag_node_id IS NOT NULL ORDER BY id
                """, (row, index) -> new Event(row.getString(1), row.getString(2), row.getString(3),
                read(row.getString(4), JsonNode.class)), claim.run().id());
    }

    public void append(Claim claim, Event event) {
        String data = event.body().toString();
        int bytes = data.getBytes(StandardCharsets.UTF_8).length;
        boolean launching = "node_started".equals(event.type());
        // 占用中继预算、拦截停止意图、持久化输出在同一条语句中。失败不会留下只有计数的节点。
        int written = jdbc.update("""
                WITH permit AS (
                    UPDATE lab_workflow_run SET queue_event_count=queue_event_count+1,queue_event_bytes=queue_event_bytes+?
                     WHERE id=? AND dag_token=? AND status='RUNNING' AND dag_lease_until>clock_timestamp()
                       AND reconcile_at>clock_timestamp() AND (NOT ? OR stop_requested_at IS NULL)
                       AND queue_event_count<? AND queue_event_bytes+?<=?
                    RETURNING id
                )
                INSERT INTO lab_run_queue_event(run_id,event_type,dag_node_id,dag_fingerprint,data)
                SELECT id,?,?,?,? FROM permit
                """, bytes, claim.run().id(), claim.token(), launching, settings.getMaxEventsPerRun(), bytes,
                settings.getMaxEventBytesPerRun(), event.type(), event.node(), event.key(), data);
        if (written != 1) {
            if (stopRequested(claim) && launching) throw new com.agent.training.lab.common.runtime.dag.NodeJournal.StopRequested();
            throw new EventLimit();
        }
    }

    public void unknown(Claim claim) {
        finish(claim, WorkflowRun.Status.UNKNOWN, null, null);
    }

    /** 持有旧令牌的进程不能覆盖新执行者的结果，包含 UNKNOWN 和审计写入。 */
    public void finish(Claim claim, WorkflowRun.Status status, JsonNode event, ExecutionTraceDTO trace) {
        if (jdbc.update("""
                UPDATE lab_workflow_run SET status=?, terminal_event=?::jsonb, finished_at=clock_timestamp(),
                       audit_payload=?::jsonb, audit_next_at=CASE WHEN ? THEN clock_timestamp() END,
                       dag_token=NULL,dag_lease_until=NULL
                 WHERE id=? AND status='RUNNING' AND dag_token=? AND dag_lease_until>clock_timestamp()
                       AND reconcile_at>clock_timestamp() AND terminal_event IS NULL
                """, status.name(), event == null ? null : event.toString(),
                trace == null ? null : json.valueToTree(trace).toString(), trace != null, claim.run().id(),
                claim.token()) != 1) throw new LeaseLost();
    }

    private <T> T read(String data, Class<T> type) {
        // 节点日志含高精度输入。经 Double 中转会让恢复后的提示词和首次执行不一致。
        try { return json.readerFor(type).with(com.fasterxml.jackson.databind.DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
                .readValue(data); }
        catch (JsonProcessingException invalid) { throw new IllegalStateException("无法读取运行快照", invalid); }
    }
}
