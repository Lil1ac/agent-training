package com.agent.training.user.notification;

import com.agent.training.common.model.PageResult;
import com.agent.training.user.dto.ArchivedRunNotice;
import com.agent.training.user.dto.SubmissionNotice;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import java.time.OffsetDateTime;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class RunInbox {
    private final JdbcTemplate jdbc;

    public void receive(ArchivedRunNotice notice) {
        jdbc.update("""
                INSERT INTO user_run_notice(trace_id,recipient_id,task_id,status,occurred_at) VALUES(?,?,?,?,?)
                ON CONFLICT(trace_id) DO NOTHING
                """, notice.traceId(), notice.recipientId(), notice.taskId(), notice.status(), notice.occurredAt());
    }

    public void receive(SubmissionNotice n) {
        // 接收旧版本在途消息时直接确认，已有的历史提醒也从列表和未读数中隐藏。
        if (n.kind() == SubmissionNotice.Kind.REVIEW_REQUIRED) return;
        jdbc.update("""
                INSERT INTO user_submission_notice(event_id,recipient_id,submitted_run_id,task_id,exam_id,kind,
                        verdict,reviewed,occurred_at) VALUES(?,?,?,?,?,?,?,?,?) ON CONFLICT DO NOTHING
                """, n.eventId(), n.recipientId(), n.submittedRunId(), n.taskId(), n.examId(), n.kind().name(),
                n.verdict(), n.reviewed(), n.occurredAt());
    }

    // 保留旧轨迹的标识和已读记录，新通知使用独立事件 ID。
    private static final String CONTENTS = """
             FROM (SELECT trace_id AS id, trace_id, NULL::uuid AS submission, task_id, NULL::uuid AS exam_id,
                          'RUN_ARCHIVED' AS kind, status, false AS reviewed, occurred_at, read_at, recipient_id
                     FROM user_run_notice
                   UNION ALL
                   SELECT event_id, NULL, submitted_run_id, task_id, exam_id, kind, verdict, reviewed, occurred_at,
                          read_at, recipient_id FROM user_submission_notice WHERE kind<>'REVIEW_REQUIRED') n WHERE recipient_id=?
            """;

    public record Item(UUID noticeId, UUID traceId, UUID submittedRunId, UUID taskId, UUID examId,
                       String kind, String status, boolean reviewed, OffsetDateTime occurredAt, boolean seen) {}
    public record InboxPage(PageResult<Item> notices, long unread) {}

    public long unread(UUID user) {
        return jdbc.queryForObject("SELECT count(*) " + CONTENTS + " AND read_at IS NULL",
                Long.class, user);
    }

    @Transactional(readOnly=true, isolation=Isolation.REPEATABLE_READ)
    public InboxPage page(UUID user, int page) {
        int size = 10;
        page = Math.max(1, page);
        var counts = jdbc.queryForObject("SELECT count(*),count(*) FILTER (WHERE read_at IS NULL) " + CONTENTS, (row, index) -> new long[]{row.getLong(1), row.getLong(2)}, user);
        var items = jdbc.query("""
                SELECT id,trace_id,submission,task_id,exam_id,kind,status,reviewed,occurred_at,read_at IS NOT NULL
                """ + CONTENTS + " ORDER BY occurred_at DESC,id DESC LIMIT ? OFFSET ?",
                (r, index) -> new Item(r.getObject(1, UUID.class), r.getObject(2, UUID.class), r.getObject(3, UUID.class),
                        r.getObject(4, UUID.class), r.getObject(5, UUID.class), r.getString(6), r.getString(7),
                        r.getBoolean(8), r.getObject(9, OffsetDateTime.class), r.getBoolean(10)),
                user, size, ((long) page-1)*size);
        return new InboxPage(new PageResult<>(items, counts[0], page, size), counts[1]);
    }

    @Transactional
    public void read(UUID user, UUID id) {
        // 包括管理员在内，每个人只能操作自己收件箱里的记录。
        jdbc.update("UPDATE user_run_notice SET read_at=now() WHERE recipient_id=? AND trace_id=? AND read_at IS NULL", user, id);
        jdbc.update("UPDATE user_submission_notice SET read_at=now() WHERE recipient_id=? AND event_id=? AND read_at IS NULL", user, id);
    }
}
