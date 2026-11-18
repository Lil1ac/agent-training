package com.agent.training.lab.core.evaluation;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.lab.common.progress.entity.StudentTaskProgress;
import com.agent.training.lab.common.progress.service.StudentTaskProgressService;
import com.agent.training.lab.common.runtime.WorkflowRunStore;
import com.agent.training.task.client.TaskClient;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.agent.training.lab.core.evaluation.MeetingNotesEvaluation.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class KnowledgeQaReviewTest {
    private static final String SAVED_CASES = "[{\"name\":\"saved\"}]";
    private final UUID submission = UUID.randomUUID();
    private final UUID reviewer = UUID.randomUUID();
    private final UUID student = UUID.randomUUID();
    private final UUID task = UUID.randomUUID();
    private final MeetingNotesEvaluationStore store = mock(MeetingNotesEvaluationStore.class);
    private final WorkflowRunStore runs = mock(WorkflowRunStore.class);
    private final StudentTaskProgressService progress = mock(StudentTaskProgressService.class);
    private final MeetingNotesEvaluationService service = new MeetingNotesEvaluationService(store, runs, progress,
            mock(TaskClient.class), mock(MeetingNotesEvaluationRunner.class));

    @Test
    void provisionalJudgmentsRequireEachCriterionAndPreserveIndependentTeacherVerdict() {
        Case pending = semantic();
        when(runs.findSubmission(submission)).thenReturn(mock(WorkflowRunStore.SubmissionEvidence.class));
        when(store.find(submission)).thenReturn(state(Status.REVIEW_REQUIRED, List.of(pending), 1));
        assertThatThrownBy(() -> service.review(submission, reviewer, true, "确认", List.of()))
                .isInstanceOf(BusinessException.class).hasMessageContaining("全部语义项");

        when(store.reviewWithCases(eq(submission), eq(Kind.KNOWLEDGE_QA), eq(reviewer), eq(Status.PASSED),
                eq("教师复核"), anyList(), eq(SAVED_CASES), isNull()))
                .thenAnswer(invocation -> {
                    when(store.find(submission)).thenReturn(state(Status.PASSED, invocation.getArgument(5), 1));
                    return true;
                });
        Detail reviewed = service.review(submission, reviewer, true, "教师复核", List.of(allCriteria(0, true)));
        assertThat(reviewed.status()).isEqualTo(Status.PASSED);
        assertThat(reviewed.cases()).singleElement().satisfies(result -> {
            assertThat(result.status()).isEqualTo(Status.PASSED);
            assertThat(result.judgments()).allMatch(item -> item.status() == Status.FAILED && item.confirmedStatus() == Status.PASSED);
        });
    }

    @Test
    void cannotOverrideObjectiveFailureOrFinalizeMissingRun() {
        when(runs.findSubmission(submission)).thenReturn(mock(WorkflowRunStore.SubmissionEvidence.class));
        Case unresolved = new Case("暂未运行", Status.REVIEW_REQUIRED, Map.of(), null, List.of(), "证据缺失");
        when(store.find(submission)).thenReturn(state(Status.REVIEW_REQUIRED, List.of(semantic(), unresolved), 2));
        assertThatThrownBy(() -> service.review(submission, reviewer, false, "不可核实",
                List.of(allCriteria(0, true)))).isInstanceOf(BusinessException.class).hasMessageContaining("未能核验");
        when(store.find(submission)).thenReturn(state(Status.FAILED, List.of(unresolved), 1));
        assertThatThrownBy(() -> service.review(submission, reviewer, true, "覆盖客观失败", List.of()))
                .isInstanceOfSatisfying(BusinessException.class, error ->
                        assertThat(error.getErrorCode()).isEqualTo("evaluation_review_conflict"));
        verify(store, never()).reviewWithCases(any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void studentSummaryShowsUnverifiedRetrievalInEitherOrderWithoutExposingCaseDetails() throws Exception {
        stubStudentSubmission();
        var passed = retrievalCase(Status.PASSED, "已执行指定资料的检索");
        var unverified = retrievalCase(Status.REVIEW_REQUIRED, "仅教师可见的检索诊断");
        var mapper = new ObjectMapper();
        for (var cases : List.of(List.of(passed, unverified), List.of(unverified, passed))) {
            when(store.find(submission)).thenReturn(state(Status.REVIEW_REQUIRED, cases, 2));

            Summary summary = service.student(student, task);
            assertThat(summary.status()).isEqualTo(Status.REVIEW_REQUIRED);
            assertThat(summary.passedCases()).isEqualTo(1);
            assertThat(summary.checks()).containsExactly(new Check("RETRIEVAL", Status.REVIEW_REQUIRED,
                    "部分检索证据暂不可核验，请等待教师处理"));
            assertThat(mapper.writeValueAsString(summary)).doesNotContain("仅教师", "cases", "judgments", "referenceText");
            assertThat(service.teacher(submission).cases()).contains(unverified);
        }
    }

    @Test
    void studentSummaryPrioritizesFailedCheckOverUnverifiedAndPassed() {
        stubStudentSubmission();
        var passed = retrievalCase(Status.PASSED, "已执行指定资料的检索");
        var unverified = retrievalCase(Status.REVIEW_REQUIRED, "仅教师可见的检索诊断");
        var failed = retrievalCase(Status.FAILED, "检索检查失败");
        for (var cases : List.of(List.of(passed, unverified, failed), List.of(failed, unverified, passed),
                List.of(unverified, failed, passed))) {
            when(store.find(submission)).thenReturn(state(Status.FAILED, cases, 3));

            assertThat(service.student(student, task).checks())
                    .containsExactly(new Check("RETRIEVAL", Status.FAILED, "检索检查失败"));
        }
    }

    @Test
    void queuesOnlySelectedUnverifiedCaseAgainstSavedCases() {
        when(runs.findSubmission(submission)).thenReturn(mock(WorkflowRunStore.SubmissionEvidence.class));
        var blocked = retrievalCase(Status.REVIEW_REQUIRED, "证据缺失");
        var cases = List.of(semantic(), blocked, retrievalCase(Status.PASSED, "已核验"));
        when(store.find(submission)).thenReturn(state(Status.REVIEW_REQUIRED, cases, cases.size()));
        when(store.retryKnowledgeQaCase(submission, 1, SAVED_CASES)).thenReturn(true);

        Detail queued = service.retryKnowledgeQaCase(submission, 1);

        assertThat(queued.status()).isEqualTo(Status.PENDING);
        assertThat(queued.cases()).containsExactlyElementsOf(cases);
        verify(store).retryKnowledgeQaCase(submission, 1, SAVED_CASES);
        verifyNoInteractions(progress);
    }

    @Test
    void rejectsSemanticRetryIncompleteOrFinalSubmissionAndStaleWrite() {
        when(runs.findSubmission(submission)).thenReturn(mock(WorkflowRunStore.SubmissionEvidence.class));
        var blocked = retrievalCase(Status.REVIEW_REQUIRED, "证据缺失");
        var cases = List.of(blocked, semantic(), retrievalCase(Status.PASSED, "已核验"));
        when(store.find(submission)).thenReturn(state(Status.REVIEW_REQUIRED, cases, cases.size()));
        assertThatThrownBy(() -> service.retryKnowledgeQaCase(submission, 1)).isInstanceOf(BusinessException.class)
                .hasMessageContaining("检索证据");
        assertThatThrownBy(() -> service.retryKnowledgeQaCase(submission, 2)).isInstanceOf(BusinessException.class)
                .hasMessageContaining("检索证据");
        assertThatThrownBy(() -> service.retryKnowledgeQaCase(submission, -1)).isInstanceOf(BusinessException.class)
                .hasMessageContaining("编号无效");
        assertThatThrownBy(() -> service.retryKnowledgeQaCase(submission, 3)).isInstanceOf(BusinessException.class)
                .hasMessageContaining("编号无效");

        when(store.find(submission)).thenReturn(state(Status.REVIEW_REQUIRED, cases, 4));
        assertThatThrownBy(() -> service.retryKnowledgeQaCase(submission, 0)).isInstanceOf(BusinessException.class)
                .hasMessageContaining("暂无可重试");
        when(store.find(submission)).thenReturn(state(Status.FAILED, cases, cases.size()));
        assertThatThrownBy(() -> service.retryKnowledgeQaCase(submission, 0)).isInstanceOf(BusinessException.class)
                .hasMessageContaining("暂无可重试");
        when(store.find(submission)).thenReturn(new MeetingNotesEvaluationStore.State(
                Status.REVIEW_REQUIRED, cases, cases.size(), null, null, null, Kind.MEETING_NOTES, SAVED_CASES, null));
        assertThatThrownBy(() -> service.retryKnowledgeQaCase(submission, 0)).isInstanceOf(BusinessException.class)
                .hasMessageContaining("暂无可重试");
        verify(store, never()).retryKnowledgeQaCase(any(), anyInt(), anyString());

        when(store.find(submission)).thenReturn(state(Status.REVIEW_REQUIRED, cases, cases.size()));
        assertThatThrownBy(() -> service.retryKnowledgeQaCase(submission, 0)).isInstanceOf(BusinessException.class)
                .hasMessageContaining("刷新后查看");
        verify(store).retryKnowledgeQaCase(submission, 0, SAVED_CASES);
    }

    private void stubStudentSubmission() {
        var state = new StudentTaskProgress();
        state.setSubmittedRunId(submission);
        when(progress.get(student, task, "standard")).thenReturn(state);
        var record = new WorkflowRunStore.Submission(submission, student, task, "standard", null, null);
        when(runs.findSubmission(submission)).thenReturn(new WorkflowRunStore.SubmissionEvidence(
                record, null, null, null, null, null, null, false));
    }

    private static Case retrievalCase(Status status, String message) {
        return new Case("仅教师可见的用例名称", status, Map.of("question", "仅教师可见的问题"), "仅教师可见的答案",
                List.of(new Check("RETRIEVAL", status, message)), "仅教师可见的用例原因",
                List.of(new Evidence("L-01", "仅教师可见的证据")), List.of(), false,
                "仅教师可见的参考段落", "仅教师可见的预期要点", "L-01");
    }

    private MeetingNotesEvaluationStore.State state(Status status, List<Case> cases, int total) {
        return new MeetingNotesEvaluationStore.State(status, cases, total, null, null, null, Kind.KNOWLEDGE_QA, SAVED_CASES, null);
    }

    private static Case semantic() {
        return new Case("语义待确认", Status.REVIEW_REQUIRED, Map.of(), "学生答案", List.of(), null, List.of(),
                KnowledgeQaJudge.CRITERIA.stream().map(code -> new Judgment(code, Status.FAILED, "模型暂定", null, null)).toList(),
                true, "参考段落", "预期要点", "L-01");
    }

    private static CaseReview allCriteria(int index, boolean passed) {
        return new CaseReview(index, KnowledgeQaJudge.CRITERIA.stream()
                .map(code -> new JudgmentReview(code, passed, passed ? "已按检索原文核实 " + code : null)).toList());
    }
}
