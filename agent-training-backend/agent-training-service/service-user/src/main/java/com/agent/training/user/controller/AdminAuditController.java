package com.agent.training.user.controller;

import com.agent.training.common.annotation.RequireAdmin;
import com.agent.training.common.model.PageResult;
import com.agent.training.user.converter.UserConverter;
import com.agent.training.user.dto.AuditLogDTO;
import com.agent.training.user.entity.AuditLog;
import com.agent.training.user.service.AuditService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin/audit")
@RequireAdmin
@RequiredArgsConstructor
public class AdminAuditController {

    private final AuditService auditService;
    private final UserConverter userConverter;

    @GetMapping("/logs")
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
