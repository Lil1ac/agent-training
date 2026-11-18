package com.agent.training.lab.admin.controller;

import com.agent.training.common.annotation.RequireAdmin;
import com.agent.training.common.model.ApiResponse;
import com.agent.training.lab.common.runtime.WorkflowRunMetrics;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/lab/admin/runtime-metrics")
@RequireAdmin
@RequiredArgsConstructor
public class AdminWorkflowRunMetricsController {
    private final WorkflowRunMetrics metrics;

    @GetMapping
    public ResponseEntity<ApiResponse<WorkflowRunMetrics.Snapshot>> snapshot() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.success(metrics.snapshot()));
    }
}
