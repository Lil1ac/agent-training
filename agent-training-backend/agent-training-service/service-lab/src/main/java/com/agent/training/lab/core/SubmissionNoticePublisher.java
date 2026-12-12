package com.agent.training.lab.core;

import com.agent.training.lab.common.runtime.ConfirmedRabbitSender;
import com.agent.training.user.dto.SubmissionNotice;
import com.agent.training.user.dto.SubmissionNotice.Kind;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.util.UUID;

@Component
@Slf4j
@RequiredArgsConstructor
public class SubmissionNoticePublisher {
    private final JdbcTemplate jdbc;
    private final ConfirmedRabbitSender sender;

    @Scheduled(fixedDelayString = "${workflow.submission-notification.poll-ms:1000}")
    public void publish() {
        for (int i = 0; i < 32; i++) {
            var batch = jdbc.query("""
                    WITH next AS (SELECT event_id FROM lab_submission_notice_outbox WHERE available_at<=now()
                        ORDER BY available_at,occurred_at,event_id LIMIT 1 FOR UPDATE SKIP LOCKED)
                    UPDATE lab_submission_notice_outbox n SET available_at=now()+interval '30 seconds'
                    FROM next WHERE n.event_id=next.event_id RETURNING n.*
                    """, (r, irow) -> new Pending(r.getObject("event_id", UUID.class),
                    r.getObject("submitted_run_id", UUID.class), r.getObject("task_id", UUID.class),
                    r.getObject("exam_id", UUID.class), r.getObject("recipient_id", UUID.class),
                    Kind.valueOf(r.getString("kind")), r.getString("verdict"), r.getBoolean("reviewed"),
                    r.getObject("occurred_at", OffsetDateTime.class)));
            if (batch.isEmpty()) return;
            var row = batch.get(0);
            try {
                var notice = new SubmissionNotice(row.id(), row.submission(), row.task(), row.exam(),
                        row.recipient(), row.kind(), row.verdict(), row.reviewed(), row.occurredAt());
                sender.send(SubmissionNotice.QUEUE, row.id(), UUID.randomUUID(), notice);
                jdbc.update("DELETE FROM lab_submission_notice_outbox WHERE event_id=?", row.id());
            } catch (Exception failure) {
                log.warn("交卷通知待补投 eventId={}, taskId={}, cause={}", row.id(), row.task(), failure.toString());
                if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
                return;
            }
        }
    }

    private record Pending(UUID id, UUID submission, UUID task, UUID exam, UUID recipient,
                           Kind kind, String verdict, boolean reviewed, OffsetDateTime occurredAt) {}
}
