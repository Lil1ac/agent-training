package com.agent.training.execution.service.impl;

import com.agent.training.common.workflow.stream.StreamEventType;
import com.agent.training.execution.entity.ExecutionTrace;
import com.agent.training.execution.mapper.ExecutionTraceMapper;
import com.agent.training.execution.service.SnapshotService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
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
        when(traceMapper.insert(org.mockito.ArgumentMatchers.any(ExecutionTrace.class))).thenReturn(1);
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
}
