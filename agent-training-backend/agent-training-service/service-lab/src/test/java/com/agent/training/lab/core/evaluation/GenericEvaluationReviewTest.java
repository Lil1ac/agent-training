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
import static org.mockito.Mockito.*;

class GenericEvaluationReviewTest {
    private final UUID submission = UUID.randomUUID();
    private final UUID task = UUID.randomUUID();
    private final UUID student = UUID.randomUUID();
    private final UUID reviewer = UUID.randomUUID();
    private final MeetingNotesEvaluationStore store = mock(MeetingNotesEvaluationStore.class);
    private final WorkflowRunStore runs = mock(WorkflowRunStore.class);
    private final StudentTaskProgressService progress = mock(StudentTaskProgressService.class);
    private final MeetingNotesEvaluationService service = new MeetingNotesEvaluationService(store, runs, progress,
            mock(TaskClient.class), mock(MeetingNotesEvaluationRunner.class));

    @Test
    void teacherCanConfirmCustomItemsIndependentlyAndStudentSeesOnlySafeResults() throws Exception {
        var progressState = new StudentTaskProgress();
        progressState.setSubmittedRunId(submission);
        when(progress.get(student, task, "standard")).thenReturn(progressState);
        var run = new WorkflowRunStore.Submission(submission, student, task, "standard", null, null);
        when(runs.findSubmission(submission)).thenReturn(new WorkflowRunStore.SubmissionEvidence(
                run, null, null, null, null, null, null, false));

        var items = List.of(new Judgment("criteria-A", Status.FAILED, "model A", "teacher quote", null),
                new Judgment("criteria-B", Status.PASSED, "model B", "teacher quote", null));
        var saved = new Case("hidden case", Status.REVIEW_REQUIRED, Map.of("key", "hidden material"), "hidden output",
                List.of(new Check("shape", Status.PASSED, "safe rule", "private label")), null, List.of(),
                items, true, null, null, null);
        when(store.find(submission)).thenReturn(state(Status.REVIEW_REQUIRED, List.of(saved)));
        assertThatThrownBy(() -> service.review(submission, reviewer, true, "复核",
                List.of(new CaseReview(0, List.of(new JudgmentReview("criteria-A", true, null))))))
                .isInstanceOf(BusinessException.class).hasMessageContaining("全部语义项");
        assertThatThrownBy(() -> service.review(submission, reviewer, false, "复核", List.of(new CaseReview(0,
                List.of(new JudgmentReview("criteria-A", true, "A 项有原文支持"), new JudgmentReview("criteria-B", true, null))))))
                .isInstanceOf(BusinessException.class).hasMessageContaining("不一致");
        assertThatThrownBy(() -> service.review(submission, reviewer, false, "复核", List.of(), "长".repeat(1001)))
                .isInstanceOf(BusinessException.class).hasMessageContaining("给学生的反馈");
        for (String invalid : java.util.Arrays.asList(null, "　 ", "长".repeat(1001))) {
            var incomplete = new CaseReview(0, List.of(new JudgmentReview("criteria-A", true, "A 项有原文支持"),
                    new JudgmentReview("criteria-B", false, invalid)));
            assertThatThrownBy(() -> service.review(submission, reviewer, false, "整卷意见", List.of(incomplete)))
                    .isInstanceOf(BusinessException.class).hasMessageContaining("criteria-B").hasMessageContaining("改判理由");
        }
        verify(store, never()).reviewWithCases(any(), any(), any(), any(), any(), anyList(), any(), any());

        when(store.reviewWithCases(eq(submission), eq(Kind.GENERIC), eq(reviewer), eq(Status.FAILED),
                eq("内部复核原因"), anyList(), eq("[]"), eq("改进建议"))).thenAnswer(invocation -> {
                    when(store.find(submission)).thenReturn(new MeetingNotesEvaluationStore.State(Status.FAILED,
                            invocation.getArgument(5), 1, null, "内部复核原因", reviewer, Kind.GENERIC, "[]", "改进建议"));
                    return true;
                });
        var result = service.review(submission, reviewer, false, "内部复核原因", List.of(new CaseReview(0,
                List.of(new JudgmentReview("criteria-B", false, " B 项证据不足 "), new JudgmentReview("criteria-A", true, "A 项有原文支持")))), "  改进建议  ");
        assertThat(result.status()).isEqualTo(Status.FAILED);
        assertThat(result.cases().get(0).judgments()).extracting(Judgment::status).containsExactly(Status.FAILED, Status.PASSED);
        assertThat(result.cases().get(0).judgments()).extracting(Judgment::confirmedStatus)
                .containsExactly(Status.PASSED, Status.FAILED);
        assertThat(result.cases().get(0).judgments()).extracting(Judgment::overrideReason)
                .containsExactly("A 项有原文支持", "B 项证据不足");
        var summary = service.student(student, task);
        assertThat(summary.checks()).extracting(Check::code).containsExactly("RULES", "SEMANTIC");
        assertThat(summary.studentFeedback()).isEqualTo("改进建议");
        assertThat(new ObjectMapper().writeValueAsString(summary))
                .doesNotContain("hidden", "criteria-A", "private label", "teacher quote", "model A", "内部复核原因",
                        "overrideReason", "A 项有原文支持", "B 项证据不足");
        // 迁移前的复核记录只有教师内部意见，没有公开反馈。
        when(store.find(submission)).thenReturn(new MeetingNotesEvaluationStore.State(Status.FAILED, result.cases(),
                1, null, "旧卷隐藏材料", reviewer, Kind.GENERIC, "[]", null));
        assertThat(new ObjectMapper().writeValueAsString(service.student(student, task)))
                .doesNotContain("studentFeedback", "旧卷隐藏材料");
    }

    @Test
    void losingTheConditionalUpdateAfterReadingAPendingReviewReportsAConflict() {
        when(runs.findSubmission(submission)).thenReturn(mock(WorkflowRunStore.SubmissionEvidence.class));
        var judgment = new Judgment("time", Status.PASSED, "模型建议通过", "当天", null);
        var saved = new Case("办理时限", Status.REVIEW_REQUIRED, Map.of(), "当天", List.of(), null,
                null, List.of(judgment), true, null, null, null);
        when(store.find(submission)).thenReturn(state(Status.REVIEW_REQUIRED, List.of(saved)));
        when(store.reviewWithCases(eq(submission), eq(Kind.GENERIC), eq(reviewer), eq(Status.FAILED),
                eq("内部意见"), anyList(), eq("[]"), eq("公开反馈"))).thenReturn(false);
        var decision = new CaseReview(0, List.of(new JudgmentReview("time", false, "缺少时限依据")));
        assertThatThrownBy(() -> service.review(submission, reviewer, false, "内部意见", List.of(decision), "公开反馈"))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.getCode()).isEqualTo(409);
                    assertThat(error.getErrorCode()).isEqualTo("evaluation_review_conflict");
                });
        verify(store).reviewWithCases(eq(submission), eq(Kind.GENERIC), eq(reviewer), eq(Status.FAILED),
                eq("内部意见"), anyList(), eq("[]"), eq("公开反馈"));
    }

    @Test
    void legacyOverrideKeepsItsModelAndTeacherVerdictsWithoutInferringAReason() throws Exception {
        var mapper = new ObjectMapper();
        var legacy = mapper.readValue("""
                {"code":"A","status":"PASSED","message":"旧建议","evidence":"旧原文","confirmedStatus":"FAILED"}
                """, Judgment.class);
        assertThat(legacy.confirmedStatus()).isEqualTo(Status.FAILED);
        assertThat(legacy.status()).isEqualTo(Status.PASSED);
        assertThat(legacy.overrideReason()).isNull();
        assertThat(mapper.writeValueAsString(legacy)).doesNotContain("overrideReason");
    }

    @Test
    void agreeingWithTheModelOrResolvingAnAbstentionDoesNotStoreAnOverrideReason() {
        when(runs.findSubmission(submission)).thenReturn(mock(WorkflowRunStore.SubmissionEvidence.class));
        var items = List.of(new Judgment("A", Status.PASSED, "建议通过", null, null),
                new Judgment("B", Status.REVIEW_REQUIRED, "暂无可靠建议", null, null));
        var saved = new Case("case", Status.REVIEW_REQUIRED, Map.of(), "", List.of(), null, null, items, true, null, null, null);
        when(store.find(submission)).thenReturn(state(Status.REVIEW_REQUIRED, List.of(saved)));
        when(store.reviewWithCases(eq(submission), eq(Kind.GENERIC), eq(reviewer), eq(Status.PASSED),
                eq("整卷意见"), anyList(), eq("[]"), isNull())).thenAnswer(call -> {
                    List<Case> confirmed = call.getArgument(5);
                    assertThat(confirmed.get(0).judgments()).allSatisfy(judgment -> {
                        assertThat(judgment.confirmedStatus()).isEqualTo(Status.PASSED);
                        assertThat(judgment.overrideReason()).isNull();
                    });
                    return true;
                });
        service.review(submission, reviewer, true, "整卷意见", List.of(new CaseReview(0,
                List.of(new JudgmentReview("A", true, "已撤销的改判理由"), new JudgmentReview("B", true, null)))));
    }

    private static MeetingNotesEvaluationStore.State state(Status status, List<Case> cases) {
        return new MeetingNotesEvaluationStore.State(status, cases, cases.size(), null, null, null, Kind.GENERIC, "[]", null);
    }
}
