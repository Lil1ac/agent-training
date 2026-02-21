package com.agent.training.execution.controller;

import com.agent.training.execution.dto.ExecutionTraceListResponse;
import com.agent.training.execution.dto.TaskStatsResponse;
import com.agent.training.execution.entity.ExecutionTrace;
import com.agent.training.execution.service.ExecutionService;
import com.dify.infra.app.workflow.dto.WorkflowRunStatusResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/execution-trace")
@Slf4j
public class ExecutionTraceController {

    @Autowired
    private ExecutionService executionService;

    /**
     * 分页查询执行记录。userId 必填；taskId、status、keyword 可选。
     */
    @GetMapping("/list")
    public ExecutionTraceListResponse getExecutionTraceList(
            @RequestParam("userId") UUID userId,
            @RequestParam(value = "taskId", required = false) UUID taskId,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "size", defaultValue = "20") int size) {
        return executionService.listByUserAndTask(userId, taskId, status, keyword, page, size);
    }

    @GetMapping("/{id}")
    public ExecutionTrace getExecutionTraceById(@PathVariable UUID id) {
        return executionService.getById(id);
    }

    /**
     * 从 Dify 拉取某次运行的实时状态与 outputs。
     */
    @GetMapping("/run-detail")
    public WorkflowRunStatusResponse getRunDetail(
            @RequestParam("taskId") UUID taskId,
            @RequestParam("workflowRunId") String workflowRunId) {
        return executionService.getRunDetail(taskId, workflowRunId);
    }

    /**
     * 按任务聚合执行统计（总次数、成功/失败/停止、平均耗时）
     */
    @GetMapping("/stats")
    public TaskStatsResponse getStats(@RequestParam("taskId") UUID taskId) {
        return executionService.getTaskStats(taskId);
    }
}
