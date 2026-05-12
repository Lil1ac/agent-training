package com.agent.training.lab.audit;

import com.agent.training.common.audit.AuditRecordRequest;
import com.agent.training.common.audit.AuditRecorder;
import com.agent.training.user.client.AuditClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.UUID;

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
