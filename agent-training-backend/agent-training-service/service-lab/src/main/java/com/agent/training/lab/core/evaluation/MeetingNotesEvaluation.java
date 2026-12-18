package com.agent.training.lab.core.evaluation;

import com.agent.training.lab.common.runtime.student.GradingUsage;
import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class MeetingNotesEvaluation {
    private MeetingNotesEvaluation() {}

    public enum Status {
        DISABLED, NOT_SUBMITTED, PENDING, RUNNING, PASSED, FAILED,
        @JsonAlias("REVIEW_REQUIRED") ERROR
    }

    static Status automaticVerdict(List<Judgment> judgments) {
        // 模型未返回可核验结论时，标记评测异常，避免将证据缺失计入成绩。
        if (judgments.isEmpty() || judgments.stream()
                .anyMatch(item -> item.status() != Status.PASSED && item.status() != Status.FAILED)) {
            return Status.ERROR;
        }
        return judgments.stream().anyMatch(item -> item.status() == Status.FAILED) ? Status.FAILED : Status.PASSED;
    }

    public enum Kind { MEETING_NOTES, KNOWLEDGE_QA, GENERIC }

    public enum RetryMode { GRADE, RUN, UNAVAILABLE }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Check(String code, Status status, String message, String label) {
        public Check(String code, Status status, String message) {
            this(code, status, message, null);
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Evidence(String citation, String text) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Judgment(String code, Status status, String message, String evidence, Status confirmedStatus,
                           String label, String criterion, String referenceText, String overrideReason) {
        public Judgment(String code, Status status, String message, String evidence, Status confirmedStatus) {
            this(code, status, message, evidence, confirmedStatus, null, null, null, null);
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties("requiresReview")
    public record Case(String name, Status status, Map<String, String> inputs, String output,
                       List<Check> checks, String reason, List<Evidence> evidence, List<Judgment> judgments,
                       String referenceText, String expectedFacts, String referenceCitation, RetryMode retryMode,
                       GradingUsage.Snapshot usage) {
        public Case(String name, Status status, Map<String, String> inputs, String output,
                    List<Check> checks, String reason, List<Evidence> evidence, List<Judgment> judgments,
                    String referenceText, String expectedFacts, String referenceCitation, RetryMode retryMode) {
            this(name, status, inputs, output, checks, reason, evidence, judgments, referenceText,
                    expectedFacts, referenceCitation, retryMode, null);
        }

        Case withUsage(GradingUsage.Snapshot metrics) {
            return new Case(name, status, inputs, output, checks, reason, evidence, judgments, referenceText,
                    expectedFacts, referenceCitation, retryMode, metrics);
        }

        Case withRetryMode(boolean hasAnswer) {
            if (status != Status.ERROR) return this;
            // 旧答卷上的评语可以展示，却不足以构造当时使用的完整模型输入。
            var mode = hasAnswer ? RetryMode.GRADE
                    : retryMode == RetryMode.GRADE || judgments != null ? RetryMode.UNAVAILABLE : RetryMode.RUN;
            return new Case(name, status, inputs, output, checks, reason, evidence, judgments, referenceText,
                    expectedFacts, referenceCitation, mode, usage);
        }

        public Case(String name, Status status, Map<String, String> inputs, String output,
                    List<Check> checks, String reason, List<Evidence> evidence, List<Judgment> judgments,
                    String referenceText, String expectedFacts, String referenceCitation) {
            this(name, status, inputs, output, checks, reason, evidence, judgments, referenceText, expectedFacts,
                    referenceCitation, null);
        }

        public Case(String name, Status status, Map<String, String> inputs, String output,
                    List<Check> checks, String reason) {
            this(name, status, inputs, output, checks, reason, null, null, null, null, null);
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Summary(Status status, UUID submittedRunId, List<Check> checks,
                          Integer passedCases, Integer totalCases, Kind kind, String studentFeedback) {
        public Summary(Status status, UUID submittedRunId, List<Check> checks, Integer passedCases, Integer totalCases) {
            this(status, submittedRunId, checks, passedCases, totalCases, null, null);
        }

        public static Summary empty(Status status) {
            return new Summary(status, null, List.of(), null, null);
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Detail(Status status, UUID submittedRunId, List<Check> checks,
                         Integer passedCases, Integer totalCases, List<Case> cases,
                         String reason, String reviewReason, UUID reviewerId, Kind kind, String studentFeedback) {
        public Detail(Status status, UUID submittedRunId, List<Check> checks, Integer passedCases, Integer totalCases,
                      List<Case> cases, String reason, String reviewReason, UUID reviewerId) {
            this(status, submittedRunId, checks, passedCases, totalCases, cases, reason, reviewReason, reviewerId, null, null);
        }
    }
}
