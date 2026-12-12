package com.agent.training.user.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

/** 一次不可变的交卷通知事件。eventId 在补投时复用，submittedRunId 始终指向原答卷。 */
public record SubmissionNotice(UUID eventId, UUID submittedRunId, UUID taskId, UUID examId,
                               UUID recipientId, Kind kind, String verdict, boolean reviewed, OffsetDateTime occurredAt) {
    public static final String QUEUE = "agent-training.submission-notification.v1";
    // 保留旧消息类型供消费者确认已在途的通知。
    public enum Kind { SUBMITTED, REVIEW_REQUIRED, RESULT_READY }

    public SubmissionNotice {
        if (eventId == null || submittedRunId == null || taskId == null || recipientId == null
                || kind == null || occurredAt == null || (kind == Kind.RESULT_READY
                ? !("PASSED".equals(verdict) || "FAILED".equals(verdict) || "ERROR".equals(verdict)) : verdict != null || reviewed)) {
            throw new IllegalArgumentException("交卷通知格式无效");
        }
    }
}
