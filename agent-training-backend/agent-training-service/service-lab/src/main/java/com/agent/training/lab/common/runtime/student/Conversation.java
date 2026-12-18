package com.agent.training.lab.common.runtime.student;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.workflow.plan.WorkflowPlan;
import com.agent.training.lab.common.runtime.NodeCapabilities.Message;
import com.agent.training.lab.common.runtime.WorkflowRun;
import com.agent.training.lab.common.runtime.WorkflowRunQueueStore;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** 同一会话是线性的。进度行锁仲裁同一请求的并发续写，数据库唯一索引兜底。 */
public record Conversation(UUID id, UUID parent, int turn) {
    private static final int WINDOW = WorkflowPlan.MAX_HISTORY_TURNS;
    private static final int CHARS = 16000;

    public static Conversation reserve(JdbcTemplate jdbc, WorkflowRun run, WorkflowRunQueueStore.Payload payload,
                                       String bindings) {
        if (!"chat".equals(payload.appMode())) return new Conversation(null, null, 0);
        var request = payload.request();
        if (request.getQuery() == null || request.getQuery().isBlank()) {
            throw new BusinessException("invalid_query", "请输入本轮问题");
        }
        UUID thread = parse(request.getConversationId());
        UUID parent = parse(request.getParentMessageId());
        if (thread == null && parent == null) return new Conversation(UUID.randomUUID(), null, 1);
        if (thread == null || parent == null) throw conflict();
        // 先取会话头，再检查父消息和版本，防止旧版本偶然匹配后重开分支。
        var rows = jdbc.query("""
                SELECT id,chat_turn,status,graph_revision=? AND dag_bindings=?::jsonb AS compatible
                  FROM lab_workflow_run
                 WHERE chat_id=? AND progress_id=? AND user_id=? AND task_id=? AND mode=? AND task_version_id=?
                   AND status NOT IN ('FAILED','STOPPED')
                 ORDER BY chat_turn DESC LIMIT 1
                """, (row, i) -> {
            if (!parent.equals(row.getObject("id", UUID.class)) || !row.getBoolean("compatible")
                    || !"SUCCEEDED".equals(row.getString("status"))) throw conflict();
            return new Conversation(thread, parent, row.getInt("chat_turn") + 1);
        }, run.graphRevision(), bindings, thread, run.progressId(), run.userId(), run.taskId(), run.mode(), run.taskVersionId());
        if (rows.isEmpty()) throw conflict();
        return rows.get(0);
    }

    private static UUID parse(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            var id = UUID.fromString(value);
            if (id.toString().equalsIgnoreCase(value)) return id;
        } catch (IllegalArgumentException ignored) {
            // 非法、已变更和无权限的会话均不披露额外信息。
        }
        throw conflict();
    }

    private static BusinessException conflict() {
        return new BusinessException("conversation_conflict", "会话已变化或不可用，请新建对话后再试");
    }

    public boolean active() { return id != null; }

    public record Pair(String question, String answer) {}
    public record Snapshot(UUID conversationId, UUID parentMessageId, int turn, List<Pair> messages) {}

    /** 只读恢复视图。排队、运行中或结果未知的头不能被后面的成功过滤条件绕过。 */
    static Snapshot resume(JdbcTemplate jdbc, UUID user, UUID task, String mode, UUID thread) {
        record Row(UUID id, int turn, Pair message) {}
        var rows = jdbc.query("""
                SELECT r.id, r.chat_turn, r.status, r.dag_input->>'query' AS question,
                       r.terminal_event#>>'{data,outputs,answer}' AS answer
                  FROM lab_workflow_run r
                  JOIN student_workflow p ON p.id=r.progress_id AND p.user_id=r.user_id AND p.mode=r.mode
                       AND p.task_id=r.task_id AND p.task_version_id=r.task_version_id
                       AND p.graph_revision=r.graph_revision
                 WHERE r.chat_id=? AND r.user_id=? AND r.task_id=? AND r.mode=? AND p.deleted=0
                       AND p.exam_id IS NULL AND r.exam_id IS NULL
                       AND r.status NOT IN ('FAILED','STOPPED')
                 ORDER BY r.chat_turn DESC LIMIT ?
                """, (row, index) -> {
            if (!"SUCCEEDED".equals(row.getString("status")) || row.getString("question") == null
                    || row.getString("answer") == null) throw conflict();
            return new Row(row.getObject("id", UUID.class), row.getInt("chat_turn"),
                    new Pair(row.getString("question"), row.getString("answer")));
        }, thread, user, task, mode, WINDOW);
        if (rows.isEmpty()) throw conflict();
        var head = rows.get(0);
        if (rows.size() != Math.min(WINDOW, head.turn())) throw conflict();
        var messages = new ArrayList<Pair>();
        for (int i = rows.size() - 1; i >= 0; i--) {
            if (rows.get(i).turn() != head.turn() - i) throw conflict();
            messages.add(rows.get(i).message());
        }
        return new Snapshot(thread, head.id(), head.turn(), List.copyOf(messages));
    }

    List<Pair> history(JdbcTemplate jdbc, WorkflowRun run) {
        if (turn <= 1) return List.of();
        // 只读已确认事件，旧终态不会被新问题改写。入队后修改画布也不影响冻结的上文。
        var pairs = jdbc.query("""
                SELECT id, chat_turn, dag_input->>'query' AS question,
                       terminal_event#>>'{data,outputs,answer}' AS answer
                  FROM lab_workflow_run
                 WHERE chat_id=? AND progress_id=? AND user_id=? AND task_id=? AND mode=? AND task_version_id=?
                   AND graph_revision=? AND status='SUCCEEDED' AND chat_turn<?
                 ORDER BY chat_turn DESC LIMIT ?
                """, (row, i) -> {
            if ((i == 0 && !parent.equals(row.getObject("id", UUID.class)))
                    || row.getInt("chat_turn") != turn - i - 1 || row.getString("question") == null
                    || row.getString("answer") == null) throw conflict();
            return new Pair(row.getString("question"), row.getString("answer"));
        }, id, run.progressId(), run.userId(), run.taskId(), run.mode(), run.taskVersionId(),
                run.graphRevision(), turn, WINDOW);
        if (pairs.size() != Math.min(WINDOW, turn - 1)) throw conflict();
        return List.copyOf(pairs);
    }

    static List<Message> withHistory(List<Pair> newestFirst, List<Message> messages, int historyTurns) {
        return withHistory(newestFirst, messages, historyTurns, Integer.MAX_VALUE);
    }

    /** Agent 的历史消息也占用同一个字节预算。按完整问答对接入，避免留下半段对话。 */
    static List<Message> withHistory(List<Pair> newestFirst, List<Message> messages, int historyTurns, int remainingBytes) {
        if (newestFirst.isEmpty() || historyTurns <= 0) return messages;
        int budget = Math.min(CHARS, 64000 - messages.stream().mapToInt(m -> m.content().length()).sum());
        int count = 0;
        for (var pair : newestFirst) {
            // 数据库查询也有限制。在模型边界再次约束轮数，其他调用者不能绕过上下文窗口。
            if (count == Math.min(WINDOW, historyTurns)) break;
            budget -= pair.question().length() + pair.answer().length();
            remainingBytes -= pair.question().getBytes(java.nio.charset.StandardCharsets.UTF_8).length
                    + pair.answer().getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
            if (remainingBytes < 0 || budget < 0 || messages.size() + 2 * (count + 1) > 16) break;
            count++;
        }
        var result = new ArrayList<Message>();
        int first = 0;
        while (first < messages.size() && "system".equals(messages.get(first).role())) result.add(messages.get(first++));
        for (int i = count - 1; i >= 0; i--) {
            var pair = newestFirst.get(i);
            result.add(new Message("user", pair.question()));
            result.add(new Message("assistant", pair.answer()));
        }
        result.addAll(messages.subList(first, messages.size()));
        return List.copyOf(result);
    }
}
