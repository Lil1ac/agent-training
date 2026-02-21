package com.agent.training.execution.service.impl;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.execution.dto.ExecutionTraceListResponse;
import com.agent.training.execution.dto.TaskStatsResponse;
import com.agent.training.execution.entity.ExecutionTrace;
import com.agent.training.execution.mapper.ExecutionTraceMapper;
import com.agent.training.execution.service.ExecutionService;
import com.agent.training.task.client.TaskClient;
import com.agent.training.task.dto.TaskDTO;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.dify.infra.app.workflow.client.DifyAppWorkflowClient;
import com.dify.infra.app.workflow.dto.WorkflowRunStatusResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@Slf4j
public class ExecutionServiceImpl extends ServiceImpl<ExecutionTraceMapper, ExecutionTrace> implements ExecutionService {

    @Autowired
    private TaskClient taskClient;

    @Autowired
    private DifyAppWorkflowClient difyAppWorkflowClient;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ExecutionTrace saveTrace(ExecutionTrace trace) {
        log.info("保存执行记录: {}", trace);
        save(trace);
        return trace;
    }

    @Override
    public ExecutionTraceListResponse listByUserAndTask(UUID userId, UUID taskId, String status, String keyword, int page, int size) {
        QueryWrapper<ExecutionTrace> q = new QueryWrapper<>();
        q.eq("deleted", 0);
        if (userId != null) {
            q.eq("user_id", userId);
        }
        if (taskId != null) {
            q.eq("task_id", taskId);
        }
        if (status != null && !status.isBlank()) {
            q.eq("status", status);
        }
        if (keyword != null && !keyword.isBlank()) {
            q.like("run_id", keyword);
        }
        int safeSize = size <= 0 ? 20 : Math.min(size, 100);
        int safePage = page <= 0 ? 1 : page;
        // COUNT 查询不能带 ORDER BY（PostgreSQL 会报错），先查总数再加排序
        long total = count(q);
        q.orderByDesc("created_at");
        Page<ExecutionTrace> pageParam = new Page<>(safePage, safeSize);
        pageParam.setSearchCount(false);
        IPage<ExecutionTrace> p = page(pageParam, q);
        return new ExecutionTraceListResponse(p.getRecords(), total);
    }

    @Override
    public WorkflowRunStatusResponse getRunDetail(UUID taskId, String workflowRunId) {
        if (taskId == null || workflowRunId == null || workflowRunId.isBlank()) {
            throw new BusinessException("bad_request", "taskId、workflowRunId 不能为空");
        }
        TaskDTO task = taskClient.getTaskById(taskId);
        if (task == null) {
            throw new BusinessException("task_not_found", "未找到任务");
        }
        if (task.getDifyApiKey() == null || task.getDifyApiKey().isBlank()) {
            throw new BusinessException("dify_api_key_missing", "任务未配置发布态 Dify API Key");
        }
        return difyAppWorkflowClient.getWorkflowRunBlocking(task.getDifyApiKey(), workflowRunId);
    }

    @Override
    public TaskStatsResponse getTaskStats(UUID taskId) {
        if (taskId == null) {
            return new TaskStatsResponse(0, 0, 0, 0, null);
        }
        QueryWrapper<ExecutionTrace> q = new QueryWrapper<>();
        q.eq("task_id", taskId).eq("deleted", 0);
        List<ExecutionTrace> list = list(q);
        long total = list.size();
        long succeeded = list.stream().filter(t -> "SUCCEEDED".equalsIgnoreCase(t.getStatus())).count();
        long failed = list.stream().filter(t -> "FAILED".equalsIgnoreCase(t.getStatus())).count();
        long stopped = list.stream().filter(t -> "STOPPED".equalsIgnoreCase(t.getStatus())).count();
        Double avgDurationMs = list.isEmpty() ? null : list.stream()
                .filter(t -> t.getDurationMs() != null)
                .mapToLong(ExecutionTrace::getDurationMs)
                .average()
                .orElse(0);
        return new TaskStatsResponse(total, succeeded, failed, stopped, avgDurationMs);
    }
}
