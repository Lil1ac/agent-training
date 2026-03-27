package com.agent.training.lab.pool.controller;

import com.agent.training.lab.pool.dto.PoolStats;
import com.agent.training.lab.pool.service.AppPoolQueueNotifyService;
import com.agent.training.lab.pool.service.WorkflowAppPoolService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/lab/pool")
@RequiredArgsConstructor
public class WorkflowAppPoolQueueController {

    private final AppPoolQueueNotifyService notifyService;
    private final WorkflowAppPoolService workflowAppPoolService;

    /**
     * 非 admin 池统计入口，便于前端在不同网关路由策略下统一访问。
     */
    @GetMapping("/stats")
    public List<PoolStats> getPoolStats(
            @RequestParam(required = false) String appMode,
            @RequestParam(defaultValue = "false") boolean includeSlots) {
        return workflowAppPoolService.getPoolStats(appMode, includeSlots);
    }

    @GetMapping("/queue/subscribe")
    public SseEmitter subscribe(@RequestParam UUID userId) {
        return notifyService.subscribe(userId);
    }
}
