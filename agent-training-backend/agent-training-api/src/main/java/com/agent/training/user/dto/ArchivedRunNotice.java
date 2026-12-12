package com.agent.training.user.dto;

import java.time.OffsetDateTime;
import java.util.Set;
import java.util.UUID;

/** 站内信只携带归档标识和公开终态，不携带节点输入输出或隐藏评测数据。 */
public record ArchivedRunNotice(int version, UUID traceId, UUID recipientId, UUID taskId,
                                String status, OffsetDateTime occurredAt) {
    public static final String QUEUE = "agent-training.run-notification.v1";
    public static final Set<String> STATUSES = Set.of("SUCCEEDED", "FAILED", "STOPPED", "UNKNOWN");

    public ArchivedRunNotice {
        if (version != 1 || traceId == null || recipientId == null || occurredAt == null
                || status == null || !STATUSES.contains(status)) {
            throw new IllegalArgumentException("运行通知格式无效");
        }
    }
}
