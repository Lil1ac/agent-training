package com.agent.training.lab.core.controller;

import com.agent.training.common.annotation.RequireTeacher;
import com.agent.training.common.auth.RequestIdentity;
import com.agent.training.common.model.ApiResponse;
import com.agent.training.lab.core.evaluation.MeetingNotesEvaluation.*;
import com.agent.training.lab.core.evaluation.MeetingNotesEvaluationService;
import com.agent.training.lab.core.validation.LabTaskAuthorization;
import com.agent.training.task.dto.MeetingNotesGradingConfig;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping({"/api/lab", "/api/lab/tests/{examId}/work/{examTaskId}", "/api/lab/exams/{examId}/work/{examTaskId}"})
@RequiredArgsConstructor
public class MeetingNotesEvaluationController {
    private final MeetingNotesEvaluationService evaluations;
    private final LabTaskAuthorization taskAuthorization;

    @GetMapping("/standard/evaluation")
    public ResponseEntity<ApiResponse<Summary>> student(@RequestParam UUID taskId) {
        UUID student = RequestIdentity.current().self(null);
        taskAuthorization.authorize(taskId);
        return protectedResult(evaluations.student(student, taskId));
    }

    @GetMapping("/me/submissions/{id}/evaluation")
    public ResponseEntity<ApiResponse<Summary>> mySubmission(@PathVariable UUID id) {
        return protectedResult(evaluations.studentSubmission(RequestIdentity.current().self(null), id));
    }

    @RequireTeacher
    @GetMapping("/submissions/{submittedRunId}/evaluation")
    public ResponseEntity<ApiResponse<Detail>> teacher(@PathVariable UUID submittedRunId) {
        return protectedResult(evaluations.teacher(submittedRunId));
    }

    @RequireTeacher
    @PostMapping("/submissions/{submittedRunId}/evaluation/cases/{caseIndex}/retry")
    public ResponseEntity<ApiResponse<Detail>> retryCase(@PathVariable UUID submittedRunId,
                                                        @PathVariable int caseIndex) {
        RequestIdentity.current().self(null);
        return protectedResult(evaluations.retryCase(submittedRunId, caseIndex));
    }

    @RequireTeacher
    @PostMapping("/meeting-notes-evaluation/preview")
    public ResponseEntity<ApiResponse<Case>> preview(@RequestBody Preview request) {
        return protectedResult(evaluations.preview(RequestIdentity.current().self(null), request.graph(), request.testCase()));
    }

    private static <T> ResponseEntity<ApiResponse<T>> protectedResult(T result) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.success(result));
    }

    public record Preview(Map<String, Object> graph, MeetingNotesGradingConfig.Case testCase) {}
}
