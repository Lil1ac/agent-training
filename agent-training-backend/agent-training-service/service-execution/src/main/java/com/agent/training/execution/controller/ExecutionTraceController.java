package com.agent.training.execution.controller;

import com.agent.training.common.annotation.Audited;
import com.agent.training.common.model.PageResult;
import com.agent.training.execution.converter.ExecutionTraceConverter;
import com.agent.training.execution.dto.DailyStatItem;
import com.agent.training.execution.dto.DashboardStatsBatchRequest;
import com.agent.training.execution.dto.DashboardStatsResponse;
import com.agent.training.execution.dto.ExecutionTraceDTO;
import com.agent.training.execution.dto.ExecutionTraceListDTO;
import com.agent.training.execution.dto.BadCaseStatItem;
import com.agent.training.execution.dto.StatsByModeResponse;
import com.agent.training.execution.dto.StudentTaskSummaryItem;
import com.agent.training.execution.dto.TaskStatsResponse;
import com.agent.training.execution.dto.TeacherOverviewResponse;
import com.agent.training.execution.service.ExecutionService;
import com.dify.infra.app.workflow.run.dto.WorkflowRunStatusResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Tag(name = "执行追踪", description = "执行记录查询与统计")
@RestController
@RequestMapping("/api/execution-trace")
@Slf4j
@RequiredArgsConstructor
public class ExecutionTraceController {

    private final ExecutionService executionService;
    private final ExecutionTraceConverter executionTraceConverter;

    /**
     * 分页查询执行记录。userId 必填；taskId、status、keyword、feedback、executionMode 可选。
     */
    @Operation(summary = "分页查询执行记录")
    @GetMapping("/list")
    public PageResult<ExecutionTraceListDTO> getExecutionTraceList(
            @RequestParam("userId") UUID userId,
            @RequestParam(value = "taskId", required = false) UUID taskId,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "feedback", required = false) String feedback,
            @RequestParam(value = "executionMode", required = false) String executionMode,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "size", defaultValue = "20") int size) {
        return executionService.listByUserAndTask(userId, taskId, status, keyword, feedback, executionMode, page, size);
    }

    /**
     * 按用户维度的 Dashboard 统计（今日实验数、成功率、平均耗时、平均 Token、满意数）。
     * 可选 taskId 限定任务。
     */
    @Operation(summary = "获取Dashboard统计")
    @GetMapping("/dashboard-stats")
    public DashboardStatsResponse getDashboardStats(
            @RequestParam("userId") UUID userId,
            @RequestParam(value = "taskId", required = false) UUID taskId) {
        return executionService.getDashboardStats(userId, taskId);
    }

    /**
     * 批量获取任务维度的 Dashboard 统计（解决前端 N+1 问题）。
     * body: { userId, taskIds }
     */
    @Operation(summary = "批量获取Dashboard统计")
    @PostMapping("/dashboard-stats/batch")
    public Map<UUID, DashboardStatsResponse> getDashboardStatsBatch(@RequestBody DashboardStatsBatchRequest request) {
        return executionService.getDashboardStatsBatch(request.getUserId(), request.getTaskIds());
    }

    @Operation(summary = "根据ID获取执行记录")
    @GetMapping("/{id}")
    public ExecutionTraceDTO getExecutionTraceById(@PathVariable UUID id) {
        return executionTraceConverter.toDTO(executionService.getById(id));
    }

    /**
     * 从 Dify 拉取某次运行的实时状态与 outputs。
     */
    @Operation(summary = "获取运行详情")
    @GetMapping("/run-detail")
    public WorkflowRunStatusResponse getRunDetail(
            @RequestParam("taskId") UUID taskId,
            @RequestParam("workflowRunId") String workflowRunId) {
        return executionService.getRunDetail(taskId, workflowRunId);
    }

    /**
     * 按任务聚合执行统计（总次数、成功/失败/停止、平均耗时）
     */
    @Operation(summary = "获取任务执行统计")
    @GetMapping("/stats")
    public TaskStatsResponse getStats(@RequestParam("taskId") UUID taskId) {
        return executionService.getTaskStats(taskId);
    }

    /**
     * 批量获取任务统计，用于解决前端 N+1 查询问题
     */
    @Operation(summary = "批量获取任务执行统计")
    @PostMapping("/stats/batch")
    public Map<UUID, TaskStatsResponse> getStatsBatch(@RequestBody List<UUID> taskIds) {
        return executionService.getTaskStatsBatch(taskIds);
    }

    /**
     * 按执行模式统计：标准演练 vs 自由实验。taskId、userId 可选。
     */
    @Operation(summary = "按模式获取执行统计")
    @GetMapping("/stats/by-mode")
    public StatsByModeResponse getStatsByMode(
            @RequestParam(value = "taskId", required = false) UUID taskId,
            @RequestParam(value = "userId", required = false) UUID userId) {
        return executionService.getStatsByMode(taskId, userId);
    }

    /**
     * 教师端：按日执行次数统计。taskId 可选；from/to 格式 yyyy-MM-dd，默认近 14 天。
     */
    @Operation(summary = "按日获取执行统计")
    @GetMapping("/stats/daily")
    public List<DailyStatItem> getStatsDaily(
            @RequestParam(value = "taskId", required = false) UUID taskId,
            @RequestParam(value = "from", required = false) String fromStr,
            @RequestParam(value = "to", required = false) String toStr) {
        LocalDate to = toStr != null && !toStr.isBlank() ? LocalDate.parse(toStr) : LocalDate.now();
        LocalDate from = fromStr != null && !fromStr.isBlank() ? LocalDate.parse(fromStr) : to.minusDays(13);
        return executionService.getStatsDaily(taskId, from, to);
    }

    /**
     * 学生端：按用户近 N 天的每日执行次数统计。taskId 可选限定任务。
     */
    @Operation(summary = "获取Dashboard每日统计")
    @GetMapping("/dashboard-stats/daily")
    public List<DailyStatItem> getDashboardStatsDaily(
            @RequestParam("userId") UUID userId,
            @RequestParam(value = "taskId", required = false) UUID taskId,
            @RequestParam(value = "days", defaultValue = "7") int days) {
        int safeDays = Math.min(Math.max(1, days), 90);
        return executionService.getDashboardStatsDaily(userId, taskId, safeDays);
    }

    /**
     * 更新执行记录的结果评价（满意/不满意）
     */
    @Operation(summary = "更新执行评价")
    @PatchMapping("/{id}/feedback")
    public void updateFeedback(@PathVariable UUID id, @RequestParam(required = false) String feedback) {
        String value = (feedback != null && ("satisfied".equals(feedback) || "unsatisfied".equals(feedback))) ? feedback : null;
        executionService.updateFeedback(id, value);
    }

    /**
     * 更新执行记录的 Bad Case 标记（逻辑幻觉/检索失败/格式错误/超时/其他）。传空则清除。
     */
    @Operation(summary = "更新Bad Case标记")
    @PatchMapping("/{id}/bad-case-tag")
    public void updateBadCaseTag(@PathVariable UUID id, @RequestParam(value = "badCaseTag", required = false) String badCaseTag) {
        executionService.updateBadCaseTag(id, badCaseTag);
    }

    /**
     * 学生端：按用户统计各 Bad Case 标签数量，用于「我的统计」薄弱环节。taskId 可选。
     */
    @Operation(summary = "获取Bad Case统计")
    @GetMapping("/dashboard-stats/bad-case")
    public List<BadCaseStatItem> getBadCaseStats(
            @RequestParam("userId") UUID userId,
            @RequestParam(value = "taskId", required = false) UUID taskId) {
        return executionService.getBadCaseStatsByUser(userId, taskId);
    }

    /**
     * 教师端：分页查询执行记录。userId 可选（不传则查全部）；taskId、status、keyword、feedback、executionMode 可选。
     */
    @Operation(summary = "教师端分页查询执行记录")
    @GetMapping("/teacher/executions")
    public PageResult<ExecutionTraceListDTO> getTeacherExecutions(
            @RequestParam(value = "userId", required = false) UUID userId,
            @RequestParam(value = "taskId", required = false) UUID taskId,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "feedback", required = false) String feedback,
            @RequestParam(value = "executionMode", required = false) String executionMode,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "size", defaultValue = "20") int size) {
        return executionService.listByUserAndTask(userId, taskId, status, keyword, feedback, executionMode, page, size);
    }

    /**
     * 教师端：导出执行记录报表（CSV）。参数同 teacher/executions，最多导出 5000 条。
     */
    @Audited(action = "export_report", summary = "导出执行记录报表")
    @Operation(summary = "导出执行记录报表")
    @GetMapping("/teacher/report/export")
    public ResponseEntity<byte[]> exportReport(
            @RequestParam(value = "userId", required = false) UUID userId,
            @RequestParam(value = "taskId", required = false) UUID taskId,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "feedback", required = false) String feedback,
            @RequestParam(value = "executionMode", required = false) String executionMode) {
        int maxExport = 5000;
        PageResult<ExecutionTraceListDTO> data = executionService.listByUserAndTask(
                userId, taskId, status, keyword, feedback, executionMode, 1, maxExport);
        String csv = buildCsv(data.getItems());
        byte[] bytes = csv.getBytes(StandardCharsets.UTF_8);
        String filename = "execution-report-" + LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE) + ".csv";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .contentLength(bytes.length)
                .body(bytes);
    }

    private static String escapeCsv(String s) {
        if (s == null) return "";
        if (s.contains(",") || s.contains("\"") || s.contains("\n")) {
            return "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }

    private static String buildCsv(List<ExecutionTraceListDTO> list) {
        StringBuilder sb = new StringBuilder();
        sb.append("id,userId,taskId,runId,status,executionMode,durationMs,createdAt\n");
        for (ExecutionTraceListDTO dto : list) {
            sb.append(escapeCsv(dto.getId() != null ? dto.getId().toString() : ""))
                    .append(",").append(escapeCsv(dto.getUserId() != null ? dto.getUserId().toString() : ""))
                    .append(",").append(escapeCsv(dto.getTaskId() != null ? dto.getTaskId().toString() : ""))
                    .append(",").append(escapeCsv(dto.getRunId()))
                    .append(",").append(escapeCsv(dto.getStatus()))
                    .append(",").append(escapeCsv(dto.getExecutionMode()))
                    .append(",").append(dto.getDurationMs() != null ? dto.getDurationMs() : "")
                    .append(",").append(escapeCsv(dto.getCreatedAt() != null ? dto.getCreatedAt().toString() : ""))
                    .append("\n");
        }
        return sb.toString();
    }

    /**
     * 教师端：工作台概览。聚合任务数、已发布数、总执行、成功率、今日执行、近 N 日趋势、任务列表（含每任务统计）。
     */
    @Operation(summary = "获取教师端工作台概览")
    @GetMapping("/teacher/overview")
    public TeacherOverviewResponse getTeacherOverview(
            @RequestParam(value = "days", defaultValue = "7") int days) {
        int safeDays = Math.min(Math.max(1, days), 31);
        return executionService.getTeacherOverview(safeDays);
    }

    /**
     * 教师端：按 (userId, taskId) 聚合执行汇总，用于「学生×任务」进度视图。taskId 可选。
     */
    @Operation(summary = "获取学生任务执行汇总")
    @GetMapping("/teacher/student-task-summary")
    public List<StudentTaskSummaryItem> getStudentTaskSummary(
            @RequestParam(value = "taskId", required = false) UUID taskId) {
        return executionService.getStudentTaskSummary(taskId);
    }
}
