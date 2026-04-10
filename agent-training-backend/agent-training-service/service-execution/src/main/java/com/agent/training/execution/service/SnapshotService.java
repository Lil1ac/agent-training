package com.agent.training.execution.service;

import com.agent.training.execution.dto.ExecutionSnapshotDTO;

import java.util.List;
import java.util.UUID;

public interface SnapshotService {
    ExecutionSnapshotDTO saveSnapshot(ExecutionSnapshotDTO dto);
    List<ExecutionSnapshotDTO> listByTraceId(UUID traceId);
}
