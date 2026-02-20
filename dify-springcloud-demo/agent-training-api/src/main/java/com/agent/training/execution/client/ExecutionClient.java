package com.agent.training.execution.client;

import com.agent.training.common.config.FeignInnerConfig;
import com.agent.training.execution.dto.ExecutionTraceDTO;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.UUID;

/**
 * Execution 服务 Feign 客户端
 */
@FeignClient(name = "agent-service-execution", contextId = "executionClient", path = "/api/executions", configuration = FeignInnerConfig.class)
public interface ExecutionClient {

    /**
     * 保存执行记录
     *
     * @param trace 执行记录
     * @return 保存后的执行记录
     */
    @PostMapping("/save-trace")
    ExecutionTraceDTO saveTrace(@RequestBody ExecutionTraceDTO trace);

    /**
     * 获取执行记录
     * @param id 记录ID
     * @return 执行记录
     */
    @GetMapping("/trace/{id}")
    ExecutionTraceDTO getTrace(@PathVariable("id") UUID id);
}
