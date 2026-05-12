package com.agent.training.lab.pool.controller;

import com.agent.training.lab.pool.dto.PoolAuditRecord;
import com.agent.training.lab.pool.dto.PoolQueueStats;
import com.agent.training.lab.pool.dto.PoolStats;
import com.agent.training.lab.pool.service.WorkflowAppPoolService;
import com.agent.training.common.annotation.RequireAdmin;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 工作流 App 池管理 API：查询池状态、手动回收僵死槽位。
 * 建议在网关或反向代理层对该路径做管理员鉴权（仅管理员可调）。
 */
@Tag(name = "应用池管理", description = "工作流App池管理与监控")
@RestController
@RequestMapping("/api/lab/admin/pool")
@RequiredArgsConstructor
@Slf4j
@RequireAdmin
public class WorkflowAppPoolController {

    private final WorkflowAppPoolService workflowAppPoolService;

    /**
     * 获取池统计。
     * @param appMode 可选，workflow | advanced-chat；不传则返回所有类型
     * @param includeSlots 是否包含槽位列表，默认 false
     */
    @Operation(summary = "获取池统计")
    @GetMapping("/stats")
    public List<PoolStats> getPoolStats(
            @RequestParam(required = false) String appMode,
            @RequestParam(defaultValue = "false") boolean includeSlots) {
        return workflowAppPoolService.getPoolStats(appMode, includeSlots);
    }

    /**
     * 手动回收指定类型的超时 busy 槽位（与定时回收逻辑一致）。
     * @param appMode 查询参数或请求体，workflow | advanced-chat；不传则回收 workflow
     * @param body 可选请求体 {"appMode": "workflow"}，与 query 参数二选一，query 优先
     */
    @Operation(summary = "手动回收僵死槽位")
    @PostMapping("/reclaim")
    public Map<String, Object> reclaimStale(
            @RequestParam(required = false) String appMode,
            @RequestBody(required = false) Map<String, String> body) {
        String mode = (appMode != null && !appMode.isBlank())
                ? appMode
                : (body != null && body.containsKey("appMode") ? body.get("appMode") : null);
        if (mode == null || mode.isBlank()) {
            mode = "workflow";
        }
        int reclaimed = workflowAppPoolService.reclaimStaleByMode(mode);
        return Map.of("appMode", mode, "reclaimed", reclaimed);
    }

    @Operation(summary = "添加池槽位（手动指定 appId）")
    @PostMapping("/slots")
    public Map<String, Object> addSlot(@RequestBody Map<String, String> body,
                                       @RequestHeader(value = "X-User-Id", required = false) String operatorUserId) {
        String appId = body == null ? null : body.get("appId");
        String appMode = body == null ? null : body.get("appMode");
        String reason = body == null ? null : body.get("reason");
        workflowAppPoolService.addSlot(appId, appMode, parseUserId(operatorUserId), reason);
        return Map.of("appId", appId, "appMode", appMode == null ? "workflow" : appMode, "status", "created");
    }

    @Operation(summary = "批量创建 App 并添加到池")
    @PostMapping("/slots/batch-create")
    public Map<String, Object> batchCreateAndAdd(@RequestBody Map<String, Object> body,
                                                 @RequestHeader(value = "X-User-Id", required = false) String operatorUserId) {
        Integer count = body == null ? 1 : (Integer) body.getOrDefault("count", 1);
        String appMode = body == null ? null : (String) body.get("appMode");
        List<String> appIds = workflowAppPoolService.batchCreateAndAdd(count, appMode, parseUserId(operatorUserId));
        return Map.of("count", appIds.size(), "appIds", appIds, "appMode", appMode == null ? "workflow" : appMode, "status", "created");
    }

    @Operation(summary = "批量删除 idle 槽位（按创建时间倒序）")
    @DeleteMapping("/slots/batch")
    public Map<String, Object> batchRemove(@RequestParam int count,
                                           @RequestParam(required = false) String appMode,
                                           @RequestHeader(value = "X-User-Id", required = false) String operatorUserId) {
        int deleted = workflowAppPoolService.batchRemove(count, appMode, parseUserId(operatorUserId));
        return Map.of("count", deleted, "appMode", appMode == null ? "workflow" : appMode, "status", "deleted");
    }

    @Operation(summary = "移除池槽位")
    @DeleteMapping("/slots/{appId}")
    public Map<String, Object> removeSlot(@PathVariable String appId,
                                          @RequestParam(required = false) String reason,
                                          @RequestHeader(value = "X-User-Id", required = false) String operatorUserId) {
        workflowAppPoolService.removeSlot(appId, parseUserId(operatorUserId), reason);
        return Map.of("appId", appId, "status", "removed");
    }

    @Operation(summary = "强制释放槽位")
    @PostMapping("/slots/{appId}/force-release")
    public Map<String, Object> forceRelease(@PathVariable String appId,
                                            @RequestBody(required = false) Map<String, String> body,
                                            @RequestHeader(value = "X-User-Id", required = false) String operatorUserId) {
        String reason = body == null ? null : body.get("reason");
        workflowAppPoolService.forceRelease(appId, parseUserId(operatorUserId), reason);
        return Map.of("appId", appId, "status", "released");
    }

    @Operation(summary = "获取队列统计")
    @GetMapping("/queue-stats")
    public List<PoolQueueStats> queueStats(@RequestParam(required = false) String appMode) {
        return workflowAppPoolService.getQueueStats(appMode);
    }

    @Operation(summary = "获取池审计记录")
    @GetMapping("/audits")
    public List<PoolAuditRecord> audits(@RequestParam(defaultValue = "50") int limit) {
        return workflowAppPoolService.listRecentAudits(limit);
    }

    private UUID parseUserId(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(raw);
        } catch (Exception ex) {
            return null;
        }
    }
}
