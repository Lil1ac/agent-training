package com.agent.training.execution.service;

import com.agent.training.common.model.PageResult;
import com.baomidou.mybatisplus.extension.service.IService;
import com.agent.training.execution.entity.ExecutionTrace;
import com.agent.training.execution.dto.DashboardStatsResponse;
import com.agent.training.execution.dto.DailyStatItem;
import com.agent.training.execution.dto.ExecutionTraceListDTO;
import com.agent.training.execution.dto.StatsByModeResponse;
import com.agent.training.execution.dto.TaskStatsResponse;
import com.agent.training.execution.dto.TeacherOverviewResponse;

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
     * 按用户、任务分页查询执行记录。status、keyword、executionMode 可选筛选。
     */
    PageResult<ExecutionTraceListDTO> listByUserAndTask(UUID userId, UUID taskId, String status, String keyword, String executionMode, int page, int size);

    /** 按列表的筛选和顺序读取教师报表，单次最多 5000 条。 */
    List<ExecutionTraceListDTO> listForReport(UUID userId, UUID taskId, String status, String keyword, String executionMode);

    /**
     * 按用户维度的 Dashboard 统计（今日实验数、成功率、平均耗时、平均 Token）。可选 taskId。
     */
    DashboardStatsResponse getDashboardStats(UUID userId, UUID taskId);

    /**
     * 批量获取任务维度的 Dashboard 统计（解决 N+1 查询问题）
     */
    Map<UUID, DashboardStatsResponse> getDashboardStatsBatch(UUID userId, List<UUID> taskIds);

    /**
     * 按任务聚合执行次数、成功/失败/停止数、平均耗时
     */
    TaskStatsResponse getTaskStats(UUID taskId);

    /**
     * 批量获取任务统计信息，用于解决 N+1 查询问题
     */
    Map<UUID, TaskStatsResponse> getTaskStatsBatch(List<UUID> taskIds);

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
     * 教师端：工作台概览。聚合任务数、已发布数、总执行、成功率、今日执行、近 N 日趋势、任务列表（含每任务统计）。
     * @param days 近几天的日趋势，默认 7
     */
    TeacherOverviewResponse getTeacherOverview(int days);

    /**
     * 教师端：按 (userId, taskId) 聚合执行汇总，用于「学生×任务」进度视图。taskId 可选。
     */
    List<com.agent.training.execution.dto.StudentTaskSummaryItem> getStudentTaskSummary(UUID taskId);
}
