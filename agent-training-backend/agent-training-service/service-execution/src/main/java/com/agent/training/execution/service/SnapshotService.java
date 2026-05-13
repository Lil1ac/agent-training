package com.agent.training.execution.service;

import com.agent.training.execution.dto.ExecutionSnapshotDTO;

import java.util.List;
import java.util.UUID;

public interface SnapshotService {
    ExecutionSnapshotDTO saveSnapshot(ExecutionSnapshotDTO dto);
    void saveSnapshots(List<ExecutionSnapshotDTO> snapshots);
    List<ExecutionSnapshotDTO> listByTraceId(UUID traceId);
}
