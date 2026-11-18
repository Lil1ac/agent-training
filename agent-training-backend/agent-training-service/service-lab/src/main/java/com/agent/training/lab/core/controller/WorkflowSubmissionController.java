package com.agent.training.lab.core.controller;

import com.agent.training.common.annotation.RequireTeacher;
import com.agent.training.common.model.ApiResponse;
import com.agent.training.lab.common.runtime.WorkflowRunStore;
import com.agent.training.lab.core.WorkflowSubmissionService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/lab/submissions")
@RequireTeacher
@RequiredArgsConstructor
public class WorkflowSubmissionController {
    private final WorkflowSubmissionService submissions;

    @GetMapping
    public List<WorkflowRunStore.Submission> list(@RequestParam(required = false) UUID taskId,
                                                  @RequestParam(required = false) UUID userId) {
        return submissions.list(taskId, userId);
    }

    @GetMapping("/{submittedRunId}")
    public ResponseEntity<ApiResponse<WorkflowSubmissionService.Detail>> get(@PathVariable UUID submittedRunId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(ApiResponse.success(submissions.get(submittedRunId)));
    }
}
