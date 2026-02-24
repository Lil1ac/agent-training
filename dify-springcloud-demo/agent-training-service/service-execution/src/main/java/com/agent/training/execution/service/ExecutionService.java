package com.agent.training.execution.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.agent.training.execution.entity.ExecutionTrace;
import com.agent.training.execution.dto.DashboardStatsResponse;
import com.agent.training.execution.dto.ExecutionTraceListResponse;
import com.agent.training.execution.dto.TaskStatsResponse;
import com.dify.infra.app.workflow.run.dto.WorkflowRunStatusResponse;

import java.util.UUID;

public interface ExecutionService extends IService<ExecutionTrace> {

    /**
     * 保存执行记录
     * @param trace 执行记录
     * @return 保存后的执行记录
     */
    ExecutionTrace saveTrace(ExecutionTrace trace);

    /**
     * 按用户、任务分页查询执行记录。status、keyword、feedback 可选筛选。
     */
    ExecutionTraceListResponse listByUserAndTask(UUID userId, UUID taskId, String status, String keyword, String feedback, int page, int size);

    /**
     * 按用户维度的 Dashboard 统计（今日实验数、成功率、平均耗时、平均 Token、满意数）。可选 taskId。
     */
    DashboardStatsResponse getDashboardStats(UUID userId, UUID taskId);

    /**
     * 从 Dify 拉取某次运行的实时状态与 outputs（需 taskId 取 apiKey）
     */
    WorkflowRunStatusResponse getRunDetail(UUID taskId, String workflowRunId);

    /**
     * 按任务聚合执行次数、成功/失败/停止数、平均耗时
     */
    TaskStatsResponse getTaskStats(UUID taskId);

    /**
     * 更新执行记录的结果评价（满意/不满意）
     */
    void updateFeedback(UUID id, String feedback);
}
