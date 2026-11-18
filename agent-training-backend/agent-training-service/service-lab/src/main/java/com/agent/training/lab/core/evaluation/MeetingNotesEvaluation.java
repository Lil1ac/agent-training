package com.agent.training.lab.core.evaluation;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class MeetingNotesEvaluation {
    private MeetingNotesEvaluation() {}

    public enum Status { DISABLED, NOT_SUBMITTED, PENDING, RUNNING, PASSED, FAILED, REVIEW_REQUIRED }

    public enum Kind { MEETING_NOTES, KNOWLEDGE_QA, GENERIC }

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

        Judgment confirm(Status verdict, String reason) {
            return new Judgment(code, status, message, evidence, verdict, label, criterion, referenceText, reason);
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Case(String name, Status status, Map<String, String> inputs, String output,
                       List<Check> checks, String reason, List<Evidence> evidence, List<Judgment> judgments,
                       Boolean requiresReview, String referenceText, String expectedFacts, String referenceCitation) {
        public Case(String name, Status status, Map<String, String> inputs, String output,
                    List<Check> checks, String reason) {
            this(name, status, inputs, output, checks, reason, null, null, null, null, null, null);
        }

        Case confirm(List<Judgment> confirmed) {
            Status verdict = checks.stream().anyMatch(item -> item.status() == Status.FAILED)
                    || confirmed.stream().anyMatch(item -> item.confirmedStatus() == Status.FAILED)
                    ? Status.FAILED : checks.stream().anyMatch(item -> item.status() == Status.REVIEW_REQUIRED)
                    ? Status.REVIEW_REQUIRED : Status.PASSED;
            return new Case(name, verdict, inputs, output, checks, null, evidence, confirmed, false,
                    referenceText, expectedFacts, referenceCitation);
        }
    }

    public record JudgmentReview(String code, Boolean passed, String overrideReason) {}

    public record CaseReview(Integer caseIndex, List<JudgmentReview> judgments) {}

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
