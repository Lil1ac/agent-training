package com.agent.training.execution.audit;

import com.agent.training.common.audit.AuditRecordRequest;
import com.agent.training.common.audit.AuditRecorder;
import com.agent.training.user.client.AuditClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Execution 服务内的审计记录器：通过 Feign 调用 user 服务的 /api/audit/record 上报。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FeignAuditRecorder implements AuditRecorder {

    private final AuditClient auditClient;

    @Override
    public void record(UUID operatorId, String action, String targetId, String summary, String ip) {
        try {
            AuditRecordRequest req = new AuditRecordRequest();
            req.setOperatorId(operatorId);
            req.setAction(action);
            req.setTargetId(targetId != null ? targetId : "");
            req.setSummary(summary != null ? summary : "");
            req.setIp(ip != null ? ip : "");
            auditClient.record(req);
        } catch (Exception e) {
            log.warn("上报操作审计失败: action={}, error={}", action, e.getMessage());
        }
    }
}
