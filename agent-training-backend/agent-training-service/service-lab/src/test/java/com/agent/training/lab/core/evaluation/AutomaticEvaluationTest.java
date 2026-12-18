package com.agent.training.lab.core.evaluation;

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

class AutomaticEvaluationTest {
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
    void automaticVerdictIsVisibleWithoutDisclosingHiddenEvidence() throws Exception {
        var progressState = new StudentTaskProgress();
        progressState.setSubmittedRunId(submission);
        when(progress.get(student, task, "standard")).thenReturn(progressState);
        var run = new WorkflowRunStore.Submission(submission, student, task, "standard", null, null);
        when(runs.findSubmission(submission)).thenReturn(new WorkflowRunStore.SubmissionEvidence(
                run, null, null, null, null, null, null, false, false));

        var items = List.of(new Judgment("criteria-A", Status.FAILED, "model A", "teacher quote", null),
                new Judgment("criteria-B", Status.PASSED, "model B", "teacher quote", null));
        var saved = new Case("hidden case", automaticVerdict(items), Map.of("key", "hidden material"), "hidden output",
                List.of(new Check("shape", Status.PASSED, "rule detail", "private label")), null, List.of(),
                items, null, null, null);
        when(store.find(submission)).thenReturn(new MeetingNotesEvaluationStore.State(Status.FAILED, List.of(saved),
                1, null, "旧卷隐藏材料", reviewer, Kind.GENERIC, "[]", null));

        var summary = service.student(student, task);
        assertThat(summary.status()).isEqualTo(Status.FAILED);
        assertThat(summary.checks()).extracting(Check::code).containsExactly("RULES", "SEMANTIC");
        assertThat(summary.checks()).extracting(Check::status).containsExactly(Status.PASSED, Status.FAILED);
        assertThat(new ObjectMapper().writeValueAsString(summary))
                .doesNotContain("hidden", "criteria-A", "private label", "teacher quote", "model A", "旧卷隐藏材料", "studentFeedback");
    }

    @Test
    void automaticVerdictNeedsAValidResultForEveryCriterion() {
        var passed = new Judgment("A", Status.PASSED, null, null, null);
        var failed = new Judgment("B", Status.FAILED, null, null, null);
        var error = new Judgment("C", Status.ERROR, null, null, null);
        assertThat(automaticVerdict(List.of(passed))).isEqualTo(Status.PASSED);
        assertThat(automaticVerdict(List.of(passed, failed))).isEqualTo(Status.FAILED);
        assertThat(automaticVerdict(List.of(failed, error))).isEqualTo(Status.ERROR);
        assertThat(automaticVerdict(List.of())).isEqualTo(Status.ERROR);
    }

    @Test
    void legacyEvidenceRemainsReadable() throws Exception {
        var mapper = new ObjectMapper();
        var legacy = mapper.readValue("""
                {"name":"旧用例","status":"REVIEW_REQUIRED","inputs":{},"checks":[],"requiresReview":true,
                 "judgments":[{"code":"A","status":"REVIEW_REQUIRED","confirmedStatus":"FAILED"}]}
                """, Case.class);
        assertThat(legacy.status()).isEqualTo(Status.ERROR);
        assertThat(legacy.judgments()).singleElement().satisfies(item -> {
            assertThat(item.status()).isEqualTo(Status.ERROR);
            assertThat(item.confirmedStatus()).isEqualTo(Status.FAILED);
        });
        assertThat(mapper.writeValueAsString(legacy)).doesNotContain("requiresReview", "REVIEW_REQUIRED");
    }
}
