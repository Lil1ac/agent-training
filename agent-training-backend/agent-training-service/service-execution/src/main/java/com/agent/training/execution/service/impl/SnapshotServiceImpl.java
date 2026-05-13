package com.agent.training.execution.service.impl;

import com.agent.training.execution.dto.ExecutionSnapshotDTO;
import com.agent.training.execution.entity.ExecutionSnapshot;
import com.agent.training.execution.mapper.ExecutionSnapshotMapper;
import com.agent.training.execution.service.SnapshotService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class SnapshotServiceImpl extends ServiceImpl<ExecutionSnapshotMapper, ExecutionSnapshot> implements SnapshotService {

    private final ExecutionSnapshotMapper snapshotMapper;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ExecutionSnapshotDTO saveSnapshot(ExecutionSnapshotDTO dto) {
        ExecutionSnapshot entity = toEntity(dto);
        snapshotMapper.insert(entity);
        return toDTO(entity);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void saveSnapshots(List<ExecutionSnapshotDTO> snapshots) {
        if (snapshots == null || snapshots.isEmpty()) {
            return;
        }
        saveBatch(snapshots.stream().map(this::toEntity).collect(Collectors.toList()));
    }

    private ExecutionSnapshot toEntity(ExecutionSnapshotDTO dto) {
        ExecutionSnapshot entity = new ExecutionSnapshot();
        entity.setId(dto.getId() != null ? dto.getId() : UUID.randomUUID());
        entity.setExecutionTraceId(dto.getExecutionTraceId());
        entity.setUserId(dto.getUserId());
        entity.setTaskId(dto.getTaskId());
        entity.setNodeId(dto.getNodeId());
        entity.setNodeIndex(dto.getNodeIndex());
        entity.setSnapshotData(dto.getSnapshotData());
        entity.setCreatedAt(OffsetDateTime.now());
        return entity;
    }

    @Override
    public List<ExecutionSnapshotDTO> listByTraceId(UUID traceId) {
        return snapshotMapper.selectList(
                new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<ExecutionSnapshot>()
                        .eq("execution_trace_id", traceId)
                        .orderByAsc("node_index")
        ).stream().map(this::toDTO).collect(Collectors.toList());
    }

    private ExecutionSnapshotDTO toDTO(ExecutionSnapshot e) {
        ExecutionSnapshotDTO dto = new ExecutionSnapshotDTO();
        dto.setId(e.getId());
        dto.setExecutionTraceId(e.getExecutionTraceId());
        dto.setUserId(e.getUserId());
        dto.setTaskId(e.getTaskId());
        dto.setNodeId(e.getNodeId());
        dto.setNodeIndex(e.getNodeIndex());
        dto.setSnapshotData(e.getSnapshotData());
        dto.setCreatedAt(e.getCreatedAt());
        return dto;
    }
}
