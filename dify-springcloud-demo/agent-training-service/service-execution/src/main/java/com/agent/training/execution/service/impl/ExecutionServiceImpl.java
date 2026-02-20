package com.agent.training.execution.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.agent.training.execution.entity.ExecutionTrace;
import com.agent.training.execution.mapper.ExecutionTraceMapper;

import com.agent.training.execution.service.ExecutionService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Slf4j
public class ExecutionServiceImpl extends ServiceImpl<ExecutionTraceMapper, ExecutionTrace> implements ExecutionService {

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ExecutionTrace saveTrace(ExecutionTrace trace) {
        log.info("保存执行记录: {}", trace);
        save(trace);
        return trace;
    }
}
