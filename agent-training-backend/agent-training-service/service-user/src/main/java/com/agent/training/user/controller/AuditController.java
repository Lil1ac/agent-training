package com.agent.training.user.controller;

import com.agent.training.common.audit.AuditRecordRequest;
import com.agent.training.common.model.PageResult;
import com.agent.training.user.converter.UserConverter;
import com.agent.training.user.dto.AuditLogDTO;
import com.agent.training.user.entity.AuditLog;
import com.agent.training.user.service.AuditService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController

@RequiredArgsConstructor
@Tag(name = "审计日志", description = "操作审计记录查询与上报")
public class AuditController {

    private final AuditService auditService;
    private final UserConverter userConverter;

    /**
     * 接收审计记录（供本服务 AOP 或其它服务经 Feign 上报）。
     */
    @Operation(summary = "上报审计记录")
    @PostMapping("/internal/audit/record")
    public void record(@RequestBody AuditRecordRequest body) {
        if (body == null) {
            return;
        }
        auditService.save(
                body.getOperatorId(),
                body.getAction() != null ? body.getAction() : "",
                body.getTargetId() != null ? body.getTargetId() : "",
                body.getSummary() != null ? body.getSummary() : "",
                body.getIp() != null ? body.getIp() : ""
        );
    }

    /**
     * 教师端：分页查询操作审计日志。
     */
    @Operation(summary = "分页查询审计日志")
    @com.agent.training.common.annotation.RequireTeacher
    @GetMapping("/api/audit/logs")
    public PageResult<AuditLogDTO> getLogs(
            @RequestParam(value = "operatorId", required = false) UUID operatorId,
            @RequestParam(value = "action", required = false) String action,
            @RequestParam(value = "from", required = false) String from,
            @RequestParam(value = "to", required = false) String to,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "size", defaultValue = "20") int size) {
        List<AuditLog> records = auditService.list(operatorId, action, from, to, page, size);
        long total = auditService.count(operatorId, action, from, to);
        return new PageResult<>(records, total, page, size).map(userConverter::toDTO);
    }
}
