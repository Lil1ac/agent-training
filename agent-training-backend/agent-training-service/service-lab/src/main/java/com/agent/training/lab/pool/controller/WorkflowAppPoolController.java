package com.agent.training.lab.pool.controller;

import com.agent.training.lab.pool.dto.PoolStats;
import com.agent.training.lab.pool.service.WorkflowAppPoolService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 工作流 App 池管理 API：查询池状态、手动回收僵死槽位。
 * 建议在网关或反向代理层对该路径做管理员鉴权（仅管理员可调）。
 */
@RestController
@RequestMapping("/api/lab/admin/pool")
@RequiredArgsConstructor
@Slf4j
public class WorkflowAppPoolController {

    private final WorkflowAppPoolService workflowAppPoolService;

    /**
     * 获取池统计。
     * @param appMode 可选，workflow | advanced-chat；不传则返回所有类型
     * @param includeSlots 是否包含槽位列表，默认 false
     */
    @GetMapping("/stats")
    public ResponseEntity<List<PoolStats>> getPoolStats(
            @RequestParam(required = false) String appMode,
            @RequestParam(defaultValue = "false") boolean includeSlots) {
        List<PoolStats> stats = workflowAppPoolService.getPoolStats(appMode, includeSlots);
        return ResponseEntity.ok(stats);
    }

    /**
     * 手动回收指定类型的超时 busy 槽位（与定时回收逻辑一致）。
     * @param appMode 查询参数或请求体，workflow | advanced-chat；不传则回收 workflow
     * @param body 可选请求体 {"appMode": "workflow"}，与 query 参数二选一，query 优先
     */
    @PostMapping("/reclaim")
    public ResponseEntity<Map<String, Object>> reclaimStale(
            @RequestParam(required = false) String appMode,
            @RequestBody(required = false) Map<String, String> body) {
        String mode = (appMode != null && !appMode.isBlank())
                ? appMode
                : (body != null && body.containsKey("appMode") ? body.get("appMode") : null);
        if (mode == null || mode.isBlank()) {
            mode = "workflow";
        }
        int reclaimed = workflowAppPoolService.reclaimStaleByMode(mode);
        return ResponseEntity.ok(Map.of("appMode", mode, "reclaimed", reclaimed));
    }
}
