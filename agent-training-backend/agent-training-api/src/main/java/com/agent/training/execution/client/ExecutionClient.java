package com.agent.training.execution.client;

import com.agent.training.common.config.FeignInnerConfig;
import com.agent.training.execution.dto.ExecutionTraceDTO;
import com.agent.training.execution.dto.ExecutionSnapshotDTO;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;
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

    /**
     * 保存节点快照（预留 / 历史兼容；当前 lab 主路径仅调用 saveTrace，未写入快照）
     */
    @PostMapping("/snapshots")
    ExecutionSnapshotDTO saveSnapshot(@RequestBody ExecutionSnapshotDTO snapshot);

    /**
     * 按执行记录查询快照列表（按 node_index 排序）
     */
    @GetMapping("/snapshots")
    List<ExecutionSnapshotDTO> listSnapshots(@RequestParam("traceId") UUID traceId);
}
