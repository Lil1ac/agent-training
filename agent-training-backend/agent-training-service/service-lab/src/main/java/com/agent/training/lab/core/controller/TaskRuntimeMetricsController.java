package com.agent.training.lab.core.controller;

import com.agent.training.common.annotation.RequireTeacher;
import com.agent.training.common.auth.RequestIdentity;
import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.model.ApiResponse;
import com.agent.training.lab.common.runtime.WorkflowRunMetrics;
import com.agent.training.task.client.TaskClient;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/lab/tasks/{taskId}/runtime-metrics")
@RequireTeacher
@RequiredArgsConstructor
public class TaskRuntimeMetricsController {
    private final TaskClient tasks;
    private final WorkflowRunMetrics metrics;

    @GetMapping
    public ResponseEntity<ApiResponse<WorkflowRunMetrics.TaskSnapshot>> snapshot(@PathVariable UUID taskId) {
        RequestIdentity identity = RequestIdentity.current();
        UUID userId = identity.self(null);
        // 授权归 Task 服务。教师 ID 来自已验证身份，管理员只检查任务是否存在。
        if (!tasks.canReadRuntimeMetrics(taskId, identity.isAdmin() ? null : userId)) {
            throw new BusinessException(403, "无权查看该任务的实时运行");
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(ApiResponse.success(metrics.snapshotForTask(taskId)));
    }
}
