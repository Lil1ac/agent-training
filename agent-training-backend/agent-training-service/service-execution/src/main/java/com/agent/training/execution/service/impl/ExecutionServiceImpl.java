package com.agent.training.execution.service.impl;

import com.agent.training.common.model.PageResult;
import com.agent.training.execution.converter.ExecutionTraceConverter;
import com.agent.training.execution.dto.BadCaseStatItem;
import com.agent.training.execution.dto.DashboardStatsResponse;
import com.agent.training.execution.dto.DailyStatItem;
import com.agent.training.execution.dto.ExecutionSnapshotDTO;
import com.agent.training.execution.dto.ExecutionTraceListDTO;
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
import com.agent.training.task.dto.TaskListDTO;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.agent.training.common.workflow.stream.StreamEventType;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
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
        log.info("保存执行记录: id={}, userId={}, taskId={}, status={}, mode={}",
                trace.getId(), trace.getUserId(), trace.getTaskId(), trace.getStatus(), trace.getExecutionMode());
        save(trace);

        List<ExecutionSnapshotDTO> snapshots = buildSnapshots(trace);
        if (!snapshots.isEmpty()) {
            snapshotService.saveSnapshots(snapshots);
        }

        return trace;
    }

    private List<ExecutionSnapshotDTO> buildSnapshots(ExecutionTrace trace) {
        List<Map<?, ?>> steps = extractSteps(trace.getParsedLogs());
        if (steps.isEmpty()) return Collections.emptyList();

        List<ExecutionSnapshotDTO> snapshots = new ArrayList<>();
        for (Map<?, ?> step : steps) {
            String event = String.valueOf(step.get(StreamEventType.KEY_EVENT));
            if (!StreamEventType.NODE_FINISHED.equals(event)) continue;

            Object index = step.get(StreamEventType.KEY_INDEX);
            if (!(index instanceof Number)) {
                // 复合节点（循环/迭代）完成事件没有 index，不生成快照
                continue;
            }

            ExecutionSnapshotDTO snap = new ExecutionSnapshotDTO();
            snap.setExecutionTraceId(trace.getId());
            snap.setUserId(trace.getUserId());
            snap.setTaskId(trace.getTaskId());
            snap.setNodeId(String.valueOf(step.get(StreamEventType.KEY_NODE_ID)));
            snap.setNodeIndex(((Number) index).intValue());
            snap.setSnapshotData(step);
            snapshots.add(snap);
        }
        return snapshots;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<?, ?>> extractSteps(Object parsedLogs) {
        if (!(parsedLogs instanceof Map)) return Collections.emptyList();
        Object stepsObj = ((Map<?, ?>) parsedLogs).get(StreamEventType.KEY_STEPS);
        if (!(stepsObj instanceof List)) return Collections.emptyList();
        List<Map<?, ?>> result = new ArrayList<>();
        for (Object item : (List<?>) stepsObj) {
            if (item instanceof Map) {
                result.add((Map<?, ?>) item);
            }
        }
        return result;
    }

    private static final List<String> BAD_CASE_TAGS = Arrays.asList("logic_hallucination", "retrieval_fail", "format_error", "timeout", "other");

    @Override
    public PageResult<ExecutionTraceListDTO> listByUserAndTask(UUID userId, UUID taskId, String status, String keyword, String feedback, String executionMode, int page, int size) {
        int safeSize = size <= 0 ? 20 : Math.min(size, 100);
        int safePage = page <= 0 ? 1 : page;
        int offset = (safePage - 1) * safeSize;

        long total = executionTraceMapper.countTraces(userId, taskId, status, keyword, feedback, executionMode);
        List<ExecutionTraceListDTO> dtoList = executionTraceMapper.searchTraces(
                userId, taskId, status, keyword, feedback, executionMode, safeSize, offset);
        return new PageResult<>(dtoList, total, safePage, safeSize);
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
    public TaskStatsResponse getTaskStats(UUID taskId) {
        if (taskId == null) {
            return new TaskStatsResponse(0, 0, 0, 0, null);
        }
        List<TaskStatsAggregateDTO> rows =
                executionTraceStatsMapper.aggregateByTaskIds(new UUID[]{taskId});
        if (rows.isEmpty()) {
            return new TaskStatsResponse(0, 0, 0, 0, null);
        }
        TaskStatsAggregateDTO row = rows.get(0);
        return new TaskStatsResponse(
                row.getTotalCount(),
                row.getSucceededCount(),
                row.getFailedCount(),
                row.getStoppedCount(),
                row.getAvgDurationMs(),
                row.getSatisfiedCount()
        );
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
        ZoneId zone = ZoneId.systemDefault();
        OffsetDateTime fromOdt = from.atStartOfDay(zone).toOffsetDateTime();
        OffsetDateTime toOdt = to.plusDays(1).atStartOfDay(zone).toOffsetDateTime();
        List<DailyStatItem> rows = executionTraceStatsMapper.aggregateDaily(null, taskId, fromOdt, toOdt, zone.getId());
        Map<String, DailyStatItem> byDate = new TreeMap<>();
        DateTimeFormatter fmt = DateTimeFormatter.ISO_LOCAL_DATE;
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            byDate.put(d.format(fmt), new DailyStatItem(d.format(fmt), 0, 0, 0, 0));
        }
        for (DailyStatItem row : rows) {
            if (row.getDate() != null && byDate.containsKey(row.getDate())) {
                byDate.put(row.getDate(), row);
            }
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
        ZoneId zone = ZoneId.systemDefault();
        OffsetDateTime fromOdt = from.atStartOfDay(zone).toOffsetDateTime();
        OffsetDateTime toOdt = to.plusDays(1).atStartOfDay(zone).toOffsetDateTime();
        List<DailyStatItem> rows = executionTraceStatsMapper.aggregateDaily(userId, taskId, fromOdt, toOdt, zone.getId());
        Map<String, DailyStatItem> byDate = new TreeMap<>();
        DateTimeFormatter fmt = DateTimeFormatter.ISO_LOCAL_DATE;
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            byDate.put(d.format(fmt), new DailyStatItem(d.format(fmt), 0, 0, 0, 0));
        }
        for (DailyStatItem row : rows) {
            if (row.getDate() != null && byDate.containsKey(row.getDate())) {
                byDate.put(row.getDate(), row);
            }
        }
        return new ArrayList<>(byDate.values());
    }

    @Override
    public StatsByModeResponse getStatsByMode(UUID taskId, UUID userId) {
        StatsByModeResponse response = executionTraceStatsMapper.countByMode(taskId, userId);
        return response != null ? response : new StatsByModeResponse(0, 0);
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
        Map<String, Long> countByTag = executionTraceStatsMapper.countBadCasesByUser(userId, taskId)
                .stream()
                .filter(item -> item.getTag() != null && !item.getTag().isBlank())
                .collect(Collectors.toMap(item -> item.getTag().toLowerCase(), BadCaseStatItem::getCount, Long::sum));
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

        List<UUID> taskIds = taskList.stream().map(TaskListDTO::getId).collect(Collectors.toList());
        Map<UUID, TaskStatsResponse> statsByTask = getTaskStatsBatch(taskIds);
        long totalRuns = 0;
        long totalSucceeded = 0;
        long totalFinished = 0;
        List<TaskOverviewItem> tasks = new ArrayList<>();
        for (TaskListDTO task : taskList) {
            UUID taskId = task.getId();
            TaskStatsResponse stats = statsByTask.getOrDefault(taskId, new TaskStatsResponse(0, 0, 0, 0, null));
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
        return executionTraceStatsMapper.summarizeStudentTasks(taskId);
    }
}
