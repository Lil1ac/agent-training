package com.agent.training.task.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.agent.training.task.entity.TaskRepository;
import org.apache.ibatis.annotations.Mapper;

/**
 * 任务仓库Mapper接口
 */
@Mapper
public interface TaskRepositoryMapper extends BaseMapper<TaskRepository> {
}
