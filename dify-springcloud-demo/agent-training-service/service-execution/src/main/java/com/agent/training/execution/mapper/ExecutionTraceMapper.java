package com.agent.training.execution.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.agent.training.execution.entity.ExecutionTrace;
import org.apache.ibatis.annotations.Mapper;

/**
 * 执行跟踪Mapper接口
 */
@Mapper
public interface ExecutionTraceMapper extends BaseMapper<ExecutionTrace> {
}
