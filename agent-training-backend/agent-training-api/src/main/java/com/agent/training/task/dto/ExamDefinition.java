package com.agent.training.task.dto;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** 公开测试只传固定题目。历史试卷的访问名单仅在服务间传递。 */
public record ExamDefinition(
        UUID id,
        UUID ownerId,
        String title,
        OffsetDateTime startsAt,
        OffsetDateTime endsAt,
        OffsetDateTime freezeAt,
        boolean publicTest,
        List<Question> questions,
        List<Candidate> candidates) {
    public record Question(UUID taskId, UUID versionId, String title, int maxPoints) {}

    public record Candidate(UUID studentId, int seat) {}

    public record TestSummary(UUID id, String title, int questionCount, int maxPoints) {}

    public record Summary(
            UUID id,
            String title,
            OffsetDateTime startsAt,
            OffsetDateTime endsAt,
            OffsetDateTime freezeAt) {}
}
