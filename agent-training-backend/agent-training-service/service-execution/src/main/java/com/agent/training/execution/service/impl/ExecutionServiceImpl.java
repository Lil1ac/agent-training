package com.agent.training.execution.service.impl;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.execution.converter.ExecutionTraceConverter;
import com.agent.training.execution.dto.BadCaseStatItem;
import com.agent.training.execution.dto.DashboardStatsResponse;
import com.agent.training.execution.dto.DailyStatItem;
import com.agent.training.execution.dto.ExecutionTraceDTO;
import com.agent.training.execution.dto.ExecutionSnapshotDTO;
import com.agent.training.execution.dto.ExecutionTraceListDTO;
import com.agent.training.execution.dto.ExecutionTraceListResponse;
import com.agent.training.execution.dto.StatsByModeResponse;
import com.agent.training.execution.dto.StudentTaskSummaryItem;
import com.agent.training.execution.dto.TaskOverviewItem;
import com.agent.training.execution.dto.TaskStatsAggregateDTO;
import com.agent.training.execution.dto.TaskStatsResponse;
import com.agent.training.execution.dto.TeacherOverviewResponse;
import com.agent.training.execution.entity.ExecutionTrace;
import com.agent.training.execution.mapper.ExecutionTraceMapper;
import com.agent.training.execution.mapper.ExecutionTraceStatsMapper;
import com.agent.training.execution.service.ExecutionService;
import com.agent.training.execution.service.SnapshotService;
import com.agent.training.task.client.TaskClient;
import com.agent.training.task.dto.TaskDTO;
import com.agent.training.task.dto.TaskListDTO;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.dify.infra.app.workflow.run.client.DifyAppWorkflowClient;
import com.dify.infra.app.workflow.run.dto.WorkflowRunStatusResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@Slf4j
public class ExecutionServiceImpl extends ServiceImpl<ExecutionTraceMapper, ExecutionTrace> implements ExecutionService {

    @Autowired
    private TaskClient taskClient;

    @Autowired
    private DifyAppWorkflowClient difyAppWorkflowClient;

    @Autowired
    private ExecutionTraceConverter executionTraceConverter;

    @Autowired
    private ExecutionTraceStatsMapper executionTraceStatsMapper;

    @Autowired
    private ExecutionTraceMapper executionTraceMapper;

    @Autowired
    private SnapshotService snapshotService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ExecutionTrace saveTrace(ExecutionTrace trace) {
        log.info("保存执行记录: {}", trace);
        save(trace);

        // 写入节点快照
        Object parsedLogs = trace.getParsedLogs();
        if (parsedLogs instanceof Map) {
            Object stepsObj = ((Map<?, ?>) parsedLogs).get("steps");
            if (stepsObj instanceof List) {
                for (Object step : (List<?>) stepsObj) {
                    if (step instanceof Map) {
                        Map<?, ?> stepMap = (Map<?, ?>) step;
                        String event = String.valueOf(stepMap.get("event"));
                        if ("node_finished".equals(event)) {
                            ExecutionSnapshotDTO snap = new ExecutionSnapshotDTO();
                            snap.setExecutionTraceId(trace.getId());
                            snap.setUserId(trace.getUserId());
                            snap.setTaskId(trace.getTaskId());
                            snap.setNodeId(String.valueOf(stepMap.get("node_id")));
                            Object index = stepMap.get("index");
                            if (index instanceof Number) {
                                snap.setNodeIndex(((Number) index).intValue());
                            }
                            snap.setSnapshotData(stepMap);
                            snapshotService.saveSnapshot(snap);
                        }
                    }
                }
            }
        }

        return trace;
    }

    private static final List<String> BAD_CASE_TAGS = Arrays.asList("logic_hallucination", "retrieval_fail", "format_error", "timeout", "other");

    @Override
    public ExecutionTraceListResponse listByUserAndTask(UUID userId, UUID taskId, String status, String keyword, String feedback, String executionMode, int page, int size) {
        int safeSize = size <= 0 ? 20 : Math.min(size, 100);
        int safePage = page <= 0 ? 1 : page;
        int offset = (safePage - 1) * safeSize;

        long total = executionTraceMapper.countTraces(userId, taskId, status, keyword, feedback, executionMode);
        List<ExecutionTraceListDTO> dtoList = executionTraceMapper.searchTraces(
                userId, taskId, status, keyword, feedback, executionMode, safeSize, offset);
        return new ExecutionTraceListResponse(dtoList, total);
    }

    @Override
    public DashboardStatsResponse getDashboardStats(UUID userId, UUID taskId) {
        if (userId == null) {
            return new DashboardStatsResponse(0, 0, null, null, null, 0);
        }
        TaskStatsAggregateDTO row;
        if (taskId != null) {
            List<TaskStatsAggregateDTO> rows =
                    executionTraceStatsMapper.aggregateByUserAndTaskIds(userId, new UUID[]{taskId});
            row = rows.isEmpty() ? null : rows.get(0);
        } else {
            row = executionTraceStatsMapper.aggregateByUser(userId);
        }
        return toDashboardStats(row);
    }

    private DashboardStatsResponse toDashboardStats(TaskStatsAggregateDTO row) {
        if (row == null) {
            return new DashboardStatsResponse(0, 0, null, null, null, 0);
        }
        long succeeded = row.getSucceededCount();
        long failed = row.getFailedCount();
        long stopped = row.getStoppedCount();
        long finished = succeeded + failed + stopped;
        Double successRate = finished == 0 ? null : (double) succeeded / finished;
        return new DashboardStatsResponse(
                row.getTodayCount(),
                row.getTotalCount(),
                successRate,
                row.getAvgDurationMs(),
                row.getAvgTokens(),
                row.getSatisfiedCount(),
                succeeded,
                failed,
                stopped
        );
    }

    @Override
    public Map<UUID, DashboardStatsResponse> getDashboardStatsBatch(UUID userId, List<UUID> taskIds) {
        Map<UUID, DashboardStatsResponse> result = new LinkedHashMap<>();
        if (taskIds == null || taskIds.isEmpty()) {
            return result;
        }
        List<TaskStatsAggregateDTO> rows;
        if (userId != null) {
            rows = executionTraceStatsMapper.aggregateByUserAndTaskIds(userId, taskIds.toArray(new UUID[0]));
        } else {
            rows = executionTraceStatsMapper.aggregateByTaskIds(taskIds.toArray(new UUID[0]));
        }
        for (TaskStatsAggregateDTO row : rows) {
            if (row.getTaskId() != null) {
                UUID tid = UUID.fromString(row.getTaskId());
                result.put(tid, toDashboardStats(row));
            }
        }
        return result;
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
        long satisfiedCount = list.stream().filter(t -> "satisfied".equalsIgnoreCase(t.getFeedback())).count();
        Double avgDurationMs = list.isEmpty() ? null : list.stream()
                .filter(t -> t.getDurationMs() != null)
                .mapToLong(ExecutionTrace::getDurationMs)
                .average()
                .orElse(0);
        return new TaskStatsResponse(total, succeeded, failed, stopped, avgDurationMs, satisfiedCount);
    }

    @Override
    public Map<UUID, TaskStatsResponse> getTaskStatsBatch(List<UUID> taskIds) {
        Map<UUID, TaskStatsResponse> result = new LinkedHashMap<>();
        if (taskIds == null || taskIds.isEmpty()) {
            return result;
        }
        List<TaskStatsAggregateDTO> rows =
                executionTraceStatsMapper.aggregateByTaskIds(taskIds.toArray(new UUID[0]));
        for (TaskStatsAggregateDTO row : rows) {
            if (row.getTaskId() != null) {
                UUID tid = UUID.fromString(row.getTaskId());
                result.put(tid, new TaskStatsResponse(
                        row.getTotalCount(),
                        row.getSucceededCount(),
                        row.getFailedCount(),
                        row.getStoppedCount(),
                        row.getAvgDurationMs(),
                        row.getSatisfiedCount()
                ));
            }
        }
        return result;
    }

    @Override
    public void updateFeedback(UUID id, String feedback) {
        ExecutionTrace trace = getById(id);
        if (trace == null) return;
        trace.setFeedback(feedback);
        updateById(trace);
    }

    @Override
    public List<DailyStatItem> getStatsDaily(UUID taskId, LocalDate from, LocalDate to) {
        if (from == null || to == null || to.isBefore(from)) {
            return List.of();
        }
        QueryWrapper<ExecutionTrace> q = new QueryWrapper<>();
        q.eq("deleted", 0);
        if (taskId != null) {
            q.eq("task_id", taskId);
        }
        ZoneId zone = ZoneId.systemDefault();
        OffsetDateTime fromOdt = from.atStartOfDay(zone).toOffsetDateTime();
        OffsetDateTime toOdt = to.plusDays(1).atStartOfDay(zone).toOffsetDateTime();
        q.ge("created_at", fromOdt);
        q.lt("created_at", toOdt);
        q.orderByAsc("created_at");
        List<ExecutionTrace> list = list(q);
        Map<String, DailyStatItem> byDate = new TreeMap<>();
        DateTimeFormatter fmt = DateTimeFormatter.ISO_LOCAL_DATE;
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            byDate.put(d.format(fmt), new DailyStatItem(d.format(fmt), 0, 0, 0, 0));
        }
        for (ExecutionTrace t : list) {
            if (t.getCreatedAt() == null) continue;
            String dateStr = t.getCreatedAt().atZoneSameInstant(zone).toLocalDate().format(fmt);
            DailyStatItem item = byDate.get(dateStr);
            if (item == null) continue;
            byDate.put(dateStr, new DailyStatItem(dateStr,
                    item.getCount() + 1,
                    item.getSucceeded() + ("SUCCEEDED".equalsIgnoreCase(t.getStatus()) ? 1 : 0),
                    item.getFailed() + ("FAILED".equalsIgnoreCase(t.getStatus()) ? 1 : 0),
                    item.getStopped() + ("STOPPED".equalsIgnoreCase(t.getStatus()) ? 1 : 0)));
        }
        return new ArrayList<>(byDate.values());
    }

    @Override
    public List<DailyStatItem> getDashboardStatsDaily(UUID userId, UUID taskId, int days) {
        if (userId == null || days <= 0) {
            return List.of();
        }
        LocalDate to = LocalDate.now(ZoneId.systemDefault());
        LocalDate from = to.minusDays(days - 1);
        QueryWrapper<ExecutionTrace> q = new QueryWrapper<>();
        q.eq("deleted", 0).eq("user_id", userId);
        if (taskId != null) {
            q.eq("task_id", taskId);
        }
        ZoneId zone = ZoneId.systemDefault();
        OffsetDateTime fromOdt = from.atStartOfDay(zone).toOffsetDateTime();
        OffsetDateTime toOdt = to.plusDays(1).atStartOfDay(zone).toOffsetDateTime();
        q.ge("created_at", fromOdt);
        q.lt("created_at", toOdt);
        q.orderByAsc("created_at");
        List<ExecutionTrace> list = list(q);
        Map<String, DailyStatItem> byDate = new TreeMap<>();
        DateTimeFormatter fmt = DateTimeFormatter.ISO_LOCAL_DATE;
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            byDate.put(d.format(fmt), new DailyStatItem(d.format(fmt), 0, 0, 0, 0));
        }
        for (ExecutionTrace t : list) {
            if (t.getCreatedAt() == null) continue;
            String dateStr = t.getCreatedAt().atZoneSameInstant(zone).toLocalDate().format(fmt);
            DailyStatItem item = byDate.get(dateStr);
            if (item == null) continue;
            byDate.put(dateStr, new DailyStatItem(dateStr,
                    item.getCount() + 1,
                    item.getSucceeded() + ("SUCCEEDED".equalsIgnoreCase(t.getStatus()) ? 1 : 0),
                    item.getFailed() + ("FAILED".equalsIgnoreCase(t.getStatus()) ? 1 : 0),
                    item.getStopped() + ("STOPPED".equalsIgnoreCase(t.getStatus()) ? 1 : 0)));
        }
        return new ArrayList<>(byDate.values());
    }

    @Override
    public StatsByModeResponse getStatsByMode(UUID taskId, UUID userId) {
        QueryWrapper<ExecutionTrace> q = new QueryWrapper<>();
        q.eq("deleted", 0);
        if (taskId != null) q.eq("task_id", taskId);
        if (userId != null) q.eq("user_id", userId);
        List<ExecutionTrace> list = list(q);
        long standard = list.stream().filter(t -> "STANDARD".equalsIgnoreCase(t.getExecutionMode())).count();
        long experiment = list.stream().filter(t -> "EXPERIMENT".equalsIgnoreCase(t.getExecutionMode())).count();
        return new StatsByModeResponse(standard, experiment);
    }

    @Override
    public void updateBadCaseTag(UUID id, String badCaseTag) {
        ExecutionTrace trace = getById(id);
        if (trace == null) return;
        String value = null;
        if (badCaseTag != null && !badCaseTag.isBlank() && BAD_CASE_TAGS.contains(badCaseTag.toLowerCase())) {
            value = badCaseTag.toLowerCase();
        }
        trace.setBadCaseTag(value);
        updateById(trace);
    }

    @Override
    public List<BadCaseStatItem> getBadCaseStatsByUser(UUID userId, UUID taskId) {
        if (userId == null) return List.of();
        QueryWrapper<ExecutionTrace> q = new QueryWrapper<>();
        q.eq("deleted", 0).eq("user_id", userId);
        if (taskId != null) q.eq("task_id", taskId);
        q.isNotNull("bad_case_tag").ne("bad_case_tag", "");
        List<ExecutionTrace> list = list(q);
        Map<String, Long> countByTag = list.stream()
                .filter(t -> t.getBadCaseTag() != null && !t.getBadCaseTag().isBlank())
                .collect(Collectors.groupingBy(t -> t.getBadCaseTag().toLowerCase(), Collectors.counting()));
        return BAD_CASE_TAGS.stream()
                .filter(countByTag::containsKey)
                .map(tag -> new BadCaseStatItem(tag, countByTag.get(tag)))
                .collect(Collectors.toList());
    }

    @Override
    public TeacherOverviewResponse getTeacherOverview(int days) {
        int safeDays = Math.min(Math.max(1, days), 31);
        LocalDate to = LocalDate.now(ZoneId.systemDefault());
        LocalDate from = to.minusDays(safeDays - 1);

        List<TaskListDTO> taskList;
        try {
            taskList = taskClient.getTaskList();
        } catch (Exception e) {
            log.warn("getTeacherOverview: getTaskList failed", e);
            taskList = new ArrayList<>();
        }

        int taskCount = taskList.size();
        int publishedCount = (int) taskList.stream()
                .filter(t -> t.getPublishStatus() != null && "PUBLISHED".equalsIgnoreCase(t.getPublishStatus().trim()))
                .count();

        long totalRuns = 0;
        long totalSucceeded = 0;
        long totalFinished = 0;
        List<TaskOverviewItem> tasks = new ArrayList<>();
        for (TaskListDTO task : taskList) {
            UUID taskId = task.getId();
            TaskStatsResponse stats = getTaskStats(taskId);
            totalRuns += stats.getTotal();
            long finished = stats.getSucceeded() + stats.getFailed() + stats.getStopped();
            totalSucceeded += stats.getSucceeded();
            totalFinished += finished;
            tasks.add(new TaskOverviewItem(
                    taskId,
                    task.getName() != null ? task.getName() : "",
                    task.getPublishStatus() != null ? task.getPublishStatus() : "",
                    stats.getTotal(),
                    stats.getSucceeded(),
                    stats.getFailed(),
                    stats.getStopped(),
                    stats.getAvgDurationMs(),
                    stats.getSatisfiedCount()
            ));
        }

        Double successRate = (totalFinished == 0) ? null : (double) totalSucceeded / totalFinished;

        List<DailyStatItem> dailyStats = getStatsDaily(null, from, to);
        String todayStr = to.format(DateTimeFormatter.ISO_LOCAL_DATE);
        long todayCount = dailyStats.stream()
                .filter(d -> todayStr.equals(d.getDate()))
                .mapToLong(DailyStatItem::getCount)
                .findFirst()
                .orElse(0L);

        return new TeacherOverviewResponse(
                taskCount,
                publishedCount,
                totalRuns,
                successRate,
                todayCount,
                dailyStats,
                tasks
        );
    }

    @Override
    public List<StudentTaskSummaryItem> getStudentTaskSummary(UUID taskId) {
        QueryWrapper<ExecutionTrace> q = new QueryWrapper<>();
        q.eq("deleted", 0);
        if (taskId != null) {
            q.eq("task_id", taskId);
        }
        q.orderByDesc("created_at");
        List<ExecutionTrace> list = list(q);
        // group by (userId, taskId), preserve order of first occurrence (latest run)
        Map<String, List<ExecutionTrace>> byKey = new LinkedHashMap<>();
        for (ExecutionTrace t : list) {
            if (t.getUserId() == null || t.getTaskId() == null) continue;
            String key = t.getUserId() + ":" + t.getTaskId();
            byKey.computeIfAbsent(key, k -> new ArrayList<>()).add(t);
        }
        List<StudentTaskSummaryItem> result = new ArrayList<>();
        for (Map.Entry<String, List<ExecutionTrace>> e : byKey.entrySet()) {
            List<ExecutionTrace> group = e.getValue();
            ExecutionTrace first = group.get(0);
            long succeeded = group.stream().filter(t -> "SUCCEEDED".equalsIgnoreCase(t.getStatus())).count();
            long failed = group.stream().filter(t -> "FAILED".equalsIgnoreCase(t.getStatus())).count();
            long stopped = group.stream().filter(t -> "STOPPED".equalsIgnoreCase(t.getStatus())).count();
            result.add(new StudentTaskSummaryItem(
                    first.getUserId(),
                    first.getTaskId(),
                    group.size(),
                    succeeded,
                    failed,
                    stopped,
                    first.getStatus(),
                    first.getCreatedAt()
            ));
        }
        return result;
    }
}
