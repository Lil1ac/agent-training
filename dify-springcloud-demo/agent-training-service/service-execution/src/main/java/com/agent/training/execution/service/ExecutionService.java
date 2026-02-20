package com.agent.training.execution.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.agent.training.execution.entity.ExecutionTrace;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Map;

import java.util.UUID;

public interface ExecutionService extends IService<ExecutionTrace> {

    /**
     * 保存执行记录
     * @param trace 执行记录
     * @return 保存后的执行记录
     */
    ExecutionTrace saveTrace(ExecutionTrace trace);
}
