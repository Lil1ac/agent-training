package com.agent.training.execution.service;

import com.agent.training.common.model.PageResult;
import com.baomidou.mybatisplus.extension.service.IService;
import com.agent.training.execution.entity.ExecutionTrace;
import com.agent.training.execution.dto.DashboardStatsResponse;
import com.agent.training.execution.dto.DailyStatItem;
import com.agent.training.execution.dto.ExecutionTraceListDTO;
import com.agent.training.execution.dto.StatsByModeResponse;
import com.agent.training.execution.dto.BadCaseStatItem;
import com.agent.training.execution.dto.TaskStatsResponse;
import com.agent.training.execution.dto.TeacherOverviewResponse;
import com.dify.infra.app.workflow.run.dto.WorkflowRunStatusResponse;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.Map;

public interface ExecutionService extends IService<ExecutionTrace> {

    /**
     * 保存执行记录
     * @param trace 执行记录
     * @return 保存后的执行记录
     */
    ExecutionTrace saveTrace(ExecutionTrace trace);

    /**
     * 按用户、任务分页查询执行记录。status、keyword、feedback、executionMode 可选筛选。
     */
    PageResult<ExecutionTraceListDTO> listByUserAndTask(UUID userId, UUID taskId, String status, String keyword, String feedback, String executionMode, int page, int size);

    /**
     * 按用户维度的 Dashboard 统计（今日实验数、成功率、平均耗时、平均 Token、满意数）。可选 taskId。
     */
    DashboardStatsResponse getDashboardStats(UUID userId, UUID taskId);

    /**
     * 批量获取任务维度的 Dashboard 统计（解决 N+1 查询问题）
     */
    Map<UUID, DashboardStatsResponse> getDashboardStatsBatch(UUID userId, List<UUID> taskIds);

    /**
     * 从 Dify 拉取某次运行的实时状态与 outputs（需 taskId 取 apiKey）
     */
    WorkflowRunStatusResponse getRunDetail(UUID taskId, String workflowRunId);

    /**
     * 按任务聚合执行次数、成功/失败/停止数、平均耗时
     */
    TaskStatsResponse getTaskStats(UUID taskId);

    /**
     * 批量获取任务统计信息，用于解决 N+1 查询问题
     */
    Map<UUID, TaskStatsResponse> getTaskStatsBatch(List<UUID> taskIds);

    /**
     * 更新执行记录的结果评价（满意/不满意）
     */
    void updateFeedback(UUID id, String feedback);

    /**
     * 教师端：按日执行次数统计。taskId 为空则全任务汇总；from/to 为日期 yyyy-MM-dd。
     */
    List<DailyStatItem> getStatsDaily(UUID taskId, LocalDate from, LocalDate to);

    /**
     * 学生端：按用户近 N 天的每日执行次数统计。taskId 可选限定任务。
     */
    List<DailyStatItem> getDashboardStatsDaily(UUID userId, UUID taskId, int days);

    /**
     * 按执行模式统计：standard（标准演练）与 experiment（自由实验）。taskId、userId 可选。
     */
    StatsByModeResponse getStatsByMode(UUID taskId, UUID userId);

    /**
     * 更新执行记录的 Bad Case 标记（仅失败/停止记录建议打标）。tag 为 null 表示清除。
     */
    void updateBadCaseTag(UUID id, String badCaseTag);

    /**
     * 学生端：按用户统计各 Bad Case 标签数量，用于「薄弱环节」展示。taskId 可选。
     */
    List<BadCaseStatItem> getBadCaseStatsByUser(UUID userId, UUID taskId);

    /**
     * 教师端：工作台概览。聚合任务数、已发布数、总执行、成功率、今日执行、近 N 日趋势、任务列表（含每任务统计）。
     * @param days 近几天的日趋势，默认 7
     */
    TeacherOverviewResponse getTeacherOverview(int days);

    /**
     * 教师端：按 (userId, taskId) 聚合执行汇总，用于「学生×任务」进度视图。taskId 可选。
     */
    List<com.agent.training.execution.dto.StudentTaskSummaryItem> getStudentTaskSummary(UUID taskId);
}
