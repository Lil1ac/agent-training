package com.agent.training.execution.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.agent.training.execution.entity.ExecutionSnapshot;
import org.apache.ibatis.annotations.Mapper;

import java.util.UUID;

@Mapper
public interface ExecutionSnapshotMapper extends BaseMapper<ExecutionSnapshot> {
}
