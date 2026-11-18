package com.agent.training.lab.core.controller;

import com.agent.training.common.annotation.RequireTeacher;
import com.agent.training.common.auth.RequestIdentity;
import com.agent.training.common.model.ApiResponse;
import com.agent.training.lab.core.evaluation.GenericEvaluationPreviewService;
import com.agent.training.lab.core.evaluation.MeetingNotesEvaluation.Case;
import com.agent.training.task.dto.GenericGradingPreview;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RequireTeacher
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/lab/generic-grading")
public class GenericEvaluationPreviewController {
    private final GenericEvaluationPreviewService evaluations;

    @PostMapping("/{taskId}/preview")
    public ResponseEntity<ApiResponse<Case>> preview(@PathVariable UUID taskId,
                                                    @RequestBody GenericGradingPreview.Request request) {
        var result = evaluations.preview(taskId, RequestIdentity.current().self(null), request);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.success(result));
    }
}
