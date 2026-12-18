package com.agent.training.execution.service.impl;

import com.agent.training.common.workflow.stream.StreamEventType;
import com.agent.training.execution.entity.ExecutionTrace;
import com.agent.training.execution.mapper.ExecutionTraceMapper;
import com.agent.training.execution.mapper.ExecutionTraceStatsMapper;
import com.agent.training.execution.dto.TaskStatsAggregateDTO;
import com.agent.training.execution.dto.DailyStatItem;
import com.agent.training.task.client.TaskClient;
import com.agent.training.task.dto.TaskListDTO;
import com.agent.training.execution.service.SnapshotService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ExecutionServiceImplTest {

    private ExecutionTraceMapper traceMapper;
    private SnapshotService snapshotService;
    private ExecutionServiceImpl service;

    @BeforeEach
    void setUp() {
        traceMapper = mock(ExecutionTraceMapper.class);
        snapshotService = mock(SnapshotService.class);
        service = new ExecutionServiceImpl();
        ReflectionTestUtils.setField(service, "baseMapper", traceMapper);
        ReflectionTestUtils.setField(service, "snapshotService", snapshotService);
        when(traceMapper.insertIfAbsent(org.mockito.ArgumentMatchers.any(ExecutionTrace.class))).thenReturn(1);
    }

    @Test
    void saveTraceBatchesNodeFinishedSnapshots() {
        UUID traceId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();
        ExecutionTrace trace = new ExecutionTrace();
        trace.setId(traceId);
        trace.setUserId(userId);
        trace.setTaskId(taskId);
        trace.setParsedLogs(Map.of(StreamEventType.KEY_STEPS, List.of(
                Map.of(StreamEventType.KEY_EVENT, StreamEventType.NODE_STARTED, StreamEventType.KEY_NODE_ID, "start"),
                Map.of(StreamEventType.KEY_EVENT, StreamEventType.NODE_FINISHED, StreamEventType.KEY_NODE_ID, "n1", StreamEventType.KEY_INDEX, 1),
                Map.of(StreamEventType.KEY_EVENT, StreamEventType.NODE_FINISHED, StreamEventType.KEY_NODE_ID, "n2", StreamEventType.KEY_INDEX, 2)
        )));

        service.saveTrace(trace);

        ArgumentCaptor<List> snapshotsCaptor = ArgumentCaptor.forClass(List.class);
        verify(snapshotService).saveSnapshots(snapshotsCaptor.capture());
        assertThat(snapshotsCaptor.getValue()).hasSize(2);
    }

    @Test
    void duplicateTraceAcknowledgesExistingRecordWithoutWritingSnapshotsAgain() {
        ExecutionTrace existing = new ExecutionTrace();
        existing.setId(UUID.randomUUID());
        existing.setRunId("workflow-run");
        existing.setUserId(UUID.randomUUID());
        when(traceMapper.insertIfAbsent(existing)).thenReturn(0);
        when(traceMapper.selectById(existing.getId())).thenReturn(existing);

        assertThat(service.saveTrace(existing)).isSameAs(existing);
        verifyNoInteractions(snapshotService);
    }

    @Test
    void teacherOverviewIncludesDraftsAndHistoricalRunsOfRemovedTasks() {
        TaskClient tasks = mock(TaskClient.class);
        ExecutionTraceStatsMapper stats = mock(ExecutionTraceStatsMapper.class);
        ReflectionTestUtils.setField(service, "taskClient", tasks);
        ReflectionTestUtils.setField(service, "executionTraceStatsMapper", stats);
        var published = task("PUBLISHED");
        when(tasks.getTaskSummaries()).thenReturn(List.of(published, task("DRAFT"), task("UNPUBLISHED")));
        var perTask = new TaskStatsAggregateDTO();
        perTask.setTaskId(published.getId().toString());
        perTask.setTotalCount(2);
        perTask.setSucceededCount(2);
        when(stats.summarizeByTaskIds(any())).thenReturn(List.of(perTask));
        // 历史总数包含已删除任务的运行；RUNNING 等非终态不进入成功率分母。
        var global = new TaskStatsAggregateDTO();
        global.setTotalCount(10);
        global.setSucceededCount(6);
        global.setFailedCount(1);
        global.setStoppedCount(1);
        when(stats.aggregateGlobal()).thenReturn(global);
        when(stats.aggregateDaily(isNull(), isNull(), any(), any(), anyString()))
                .thenReturn(List.of(new DailyStatItem(LocalDate.now().toString(), 10, 6, 1, 1)));

        var overview = service.getTeacherOverview(7);

        assertThat(overview.getTaskCount()).isEqualTo(3);
        assertThat(overview.getPublishedCount()).isEqualTo(1);
        assertThat(overview.getTotalRuns()).isEqualTo(10);
        assertThat(overview.getSuccessRate()).isEqualTo(0.75);
        assertThat(overview.getTodayCount()).isEqualTo(10);
        assertThat(overview.getDailyStats()).hasSize(7);
        assertThat(overview.getDailyStats().stream().mapToLong(DailyStatItem::getCount).sum()).isEqualTo(10);
        assertThat(overview.getTasks()).hasSize(3);
    }

    @Test
    void dashboardBatchAcrossUsersStillIncludesAverageTokens() {
        ExecutionTraceStatsMapper stats = mock(ExecutionTraceStatsMapper.class);
        ReflectionTestUtils.setField(service, "executionTraceStatsMapper", stats);
        UUID taskId = UUID.randomUUID();
        var aggregate = new TaskStatsAggregateDTO();
        aggregate.setTaskId(taskId.toString());
        aggregate.setAvgTokens(24.0);
        when(stats.aggregateByTaskIds(any())).thenReturn(List.of(aggregate));

        assertThat(service.getDashboardStatsBatch(null, List.of(taskId)).get(taskId).getAvgTokens())
                .isEqualTo(24.0);
    }

    @Test
    void unavailableTaskServiceDoesNotMasqueradeAsAnEmptyOverview() {
        TaskClient tasks = mock(TaskClient.class);
        ReflectionTestUtils.setField(service, "taskClient", tasks);
        when(tasks.getTaskSummaries()).thenThrow(new IllegalStateException("task service unavailable"));
        assertThatThrownBy(() -> service.getTeacherOverview(7))
                .isInstanceOf(IllegalStateException.class).hasMessage("task service unavailable");
    }

    private TaskListDTO task(String status) {
        TaskListDTO task = new TaskListDTO();
        task.setId(UUID.randomUUID());
        task.setPublishStatus(status);
        return task;
    }
}
