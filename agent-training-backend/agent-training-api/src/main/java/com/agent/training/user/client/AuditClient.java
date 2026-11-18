package com.agent.training.user.client;

import com.agent.training.common.audit.AuditRecordRequest;
import com.agent.training.common.config.FeignInnerConfig;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

/**
 * 调用 user 服务的审计记录接口，供其它服务（如 task）通过 Feign 上报审计。
 */
@FeignClient(name = "agent-service-user", contextId = "auditClient", path = "/internal/audit", configuration = FeignInnerConfig.class)
public interface AuditClient {

    @PostMapping("/record")
    void record(@RequestBody AuditRecordRequest request);
}
