package com.agent.training.user.audit;

import com.agent.training.common.audit.AuditRecorder;
import com.agent.training.user.service.AuditService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * User 服务内的审计记录器实现，直接落库。
 */
@Component
@RequiredArgsConstructor
public class AuditRecorderImpl implements AuditRecorder {

    private final AuditService auditService;

    @Override
    public void record(UUID operatorId, String action, String targetId, String summary, String ip) {
        auditService.save(operatorId, action, targetId, summary != null ? summary : "", ip != null ? ip : "");
    }
}
