package com.agent.training.lab.common.runtime;

import com.agent.training.common.auth.RequestIdentity;
import com.agent.training.common.exception.BusinessException;
import com.agent.training.execution.client.LabRunAuditClient;
import com.agent.training.execution.dto.RunAuditPayload;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
public class RunAuditController implements LabRunAuditClient {
    private final WorkflowRunStore store;

    public RunAuditPayload read(UUID id) {
        requireExecution();
        var payload = store.readAudit(id);
        if (payload == null) throw new BusinessException("audit_not_found", "未找到该运行的审计");
        return payload;
    }

    public UUID persisted(UUID id) {
        requireExecution();
        store.acknowledgePersisted(id);
        return id;
    }

    private static void requireExecution() {
        if (!"agent-service-execution".equals(RequestIdentity.current().serviceName())) {
            throw new BusinessException(403, "仅 Execution 可读取载荷和确认审计落库");
        }
    }
}
